package com.lumina.backend.service.usuario;

import com.lumina.backend.dto.usuario.DesativacaoPreviewResponse;
import com.lumina.backend.dto.usuario.RedefinirSenhaPrimeiroAcessoRequest;
import com.lumina.backend.dto.usuario.UsuarioAcessoResponse;
import com.lumina.backend.dto.usuario.UsuarioAtualizacaoRequest;
import com.lumina.backend.dto.usuario.UsuarioCadastroRequest;
import com.lumina.backend.dto.usuario.UsuarioMapper;
import com.lumina.backend.dto.usuario.UsuarioSessaoDto;
import com.lumina.backend.dto.usuario.UsuarioTokenDto;
import com.lumina.backend.exception.CpfDuplicadoException;
import com.lumina.backend.exception.EmailDuplicadoException;
import com.lumina.backend.exception.EntidadeNaoEncontradaException;
import com.lumina.backend.exception.RegraNegocioException;
import com.lumina.backend.exception.SenhaProvisoriaExpiradaException;
import com.lumina.backend.model.Perfil;
import com.lumina.backend.model.Usuario;
import com.lumina.backend.repository.ConsultaRepository;
import com.lumina.backend.repository.PerfilRepository;
import com.lumina.backend.repository.UsuarioRepository;
import com.lumina.backend.security.GerenciadorTokenJwt;
import com.lumina.backend.service.consulta.AgendaCacheService;
import com.lumina.backend.service.email.EmailService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

@Service
public class UsuarioService {

    private static final String PERFIL_DENTISTA = "DENTISTA";
    private static final String PERFIL_RECEPCIONISTA = "RECEPCIONISTA";
    private static final Set<String> CRO_PLACEHOLDERS = Set.of("N/A", "NA", "-", "NONE", "NULL");

    private final UsuarioRepository usuarioRepository;
    private final PerfilRepository perfilRepository;
    private final ConsultaRepository consultaRepository;
    private final AuthenticationManager authenticationManager;
    private final GerenciadorTokenJwt gerenciadorTokenJwt;
    private final PasswordEncoder passwordEncoder;
    private final GeradorSenhaService geradorSenhaService;
    private final EmailService emailService;
    private final Clock clock;
    private final long validadeSenhaTemporariaHoras;
    private AgendaCacheService agendaCache = AgendaCacheService.desativado();

    /** Cache da agenda: cada consulta cacheada leva junto os dados do dentista. */
    @Autowired
    public void setAgendaCache(AgendaCacheService agendaCache) {
        this.agendaCache = agendaCache != null ? agendaCache : AgendaCacheService.desativado();
    }

    public UsuarioService(UsuarioRepository usuarioRepository,
                          PerfilRepository perfilRepository,
                          ConsultaRepository consultaRepository,
                          AuthenticationManager authenticationManager,
                          GerenciadorTokenJwt gerenciadorTokenJwt,
                          PasswordEncoder passwordEncoder,
                          GeradorSenhaService geradorSenhaService,
                          EmailService emailService,
                          Clock clock,
                          @Value("${lumina.seguranca.senha-temporaria-validade-horas:72}") long validadeSenhaTemporariaHoras) {
        this.usuarioRepository = usuarioRepository;
        this.perfilRepository = perfilRepository;
        this.consultaRepository = consultaRepository;
        this.authenticationManager = authenticationManager;
        this.gerenciadorTokenJwt = gerenciadorTokenJwt;
        this.passwordEncoder = passwordEncoder;
        this.geradorSenhaService = geradorSenhaService;
        this.emailService = emailService;
        this.clock = clock;
        this.validadeSenhaTemporariaHoras = validadeSenhaTemporariaHoras;
    }

    public Usuario salvar(Usuario usuario) {
        return usuarioRepository.save(usuario);
    }

    public UsuarioAcessoResponse cadastrar(UsuarioCadastroRequest request) {
        String emailNormalizado = normalizarEmail(request.email());
        String cpfLimpo = higienizarCpf(request.cpf());

        if (usuarioRepository.existsByEmailIgnoreCase(emailNormalizado)) {
            throw new EmailDuplicadoException("Já existe um usuário com este e-mail.");
        }
        if (usuarioRepository.existsByCpf(cpfLimpo)) {
            throw new CpfDuplicadoException("Já existe um usuário com este CPF.");
        }

        Perfil perfil = buscarPerfilPermitido(request.fkPerfil(), null);
        String croValidado = validarECoercerCro(perfil, request.cro());

        String senhaProvisoria = geradorSenhaService.gerarSenhaProvisoria();
        LocalDateTime agora = LocalDateTime.now(clock);
        LocalDateTime expiraEm = agora.plusHours(validadeSenhaTemporariaHoras);

        Usuario novoUsuario = new Usuario();
        novoUsuario.setNome(request.nome().trim());
        novoUsuario.setCpf(cpfLimpo);
        novoUsuario.setEmail(emailNormalizado);
        novoUsuario.setSenha(passwordEncoder.encode(senhaProvisoria));
        novoUsuario.setPerfil(perfil);
        novoUsuario.setCro(croValidado);
        novoUsuario.setAtivo(true);
        novoUsuario.setPrimeiroAcesso(true);
        novoUsuario.setSenhaTemporariaExpiraEm(expiraEm);
        novoUsuario.setDataDesativacao(null);

        Usuario salvo = usuarioRepository.save(novoUsuario);
        boolean emailEnviado = emailService.enviarAcessoProvisorio(salvo.getEmail(), salvo.getNome(), senhaProvisoria, expiraEm);
        String avisoEmail = emailEnviado ? null : "Usuário cadastrado, mas não foi possível enviar o e-mail";

        return UsuarioMapper.toAcessoDto(salvo, emailEnviado, avisoEmail);
    }

    public List<Usuario> listar() {
        return usuarioRepository.findAll();
    }

    public Page<Usuario> listarPaginado(Integer fkPerfil, String nome, Pageable pageable) {
        return listarPaginado(fkPerfil, nome, null, null, pageable);
    }

    public Page<Usuario> listarPaginado(Integer fkPerfil, String nome, String termo, Boolean ativo, Pageable pageable) {
        String termoEfetivo = (termo != null && !termo.isBlank()) ? termo : nome;
        String termoTexto = (termoEfetivo == null || termoEfetivo.isBlank()) ? null : termoEfetivo.trim();
        String termoDigitos = null;
        if (termoTexto != null) {
            String apenasDigitos = termoTexto.replaceAll("\\D", "");
            if (!apenasDigitos.isEmpty()) {
                termoDigitos = apenasDigitos;
            }
        }
        return usuarioRepository.buscarComFiltros(fkPerfil, ativo, termoTexto, termoDigitos, paginacaoOrdenadaPorNome(pageable));
    }

    /**
     * Dentistas ativos (perfil DENTISTA) para seletores de agendamento, com busca parcial por nome.
     */
    public Page<Usuario> listarDentistasAtivos(String nome, Pageable pageable) {
        String filtro = (nome == null || nome.isBlank()) ? null : nome.trim();
        return usuarioRepository.buscarDentistasAtivos(filtro, paginacaoOrdenadaPorNome(pageable));
    }

    public Optional<Usuario> buscarPorId(Long id) {
        if (id == null) {
            return Optional.empty();
        }
        return usuarioRepository.findById(id);
    }

    public UsuarioTokenDto autenticar(Usuario usuario) {
        String emailNormalizado = normalizarEmail(usuario.getEmail());
        final UsernamePasswordAuthenticationToken credentials = new UsernamePasswordAuthenticationToken(
                emailNormalizado, usuario.getSenha());

        final Authentication authentication = this.authenticationManager.authenticate(credentials);

        Usuario usuarioAutenticado = usuarioRepository.findByEmailIgnoreCase(emailNormalizado)
                .orElseThrow(() -> new ResponseStatusException(404, "Email do usuário não cadastrado", null));

        SecurityContextHolder.getContext().setAuthentication(authentication);

        final String token = gerenciadorTokenJwt.generateToken(authentication);

        return UsuarioMapper.of(usuarioAutenticado, token);
    }

    public DesativacaoPreviewResponse obterPreviewDesativacao(Long id) {
        Usuario alvo = buscarExistente(id);
        long consultasFuturas = 0L;
        if (isDentista(alvo.getPerfil())) {
            LocalDateTime agora = LocalDateTime.now(clock);
            consultasFuturas = consultaRepository.countConsultasFuturasAtivasPorDentista(
                    id, agora.toLocalDate(), agora.toLocalTime());
        }
        return new DesativacaoPreviewResponse(id, consultasFuturas);
    }

    public void desativar(Long id, String emailLogado) {
        Usuario alvo = buscarExistente(id);
        if (emailLogado != null && alvo.getEmail() != null
                && alvo.getEmail().equalsIgnoreCase(emailLogado.trim())) {
            throw new RegraNegocioException("Você não pode desativar o próprio usuário.");
        }
        alvo.setAtivo(false);
        alvo.setDataDesativacao(LocalDateTime.now(clock));
        usuarioRepository.save(alvo);
        agendaCache.invalidarTudo();
    }

    public void reativar(Long id) {
        Usuario alvo = buscarExistente(id);
        alvo.setAtivo(true);
        alvo.setDataDesativacao(null);
        usuarioRepository.save(alvo);
        agendaCache.invalidarTudo();
    }

    public UsuarioAcessoResponse reenviarAcesso(Long id) {
        Usuario usuario = buscarExistente(id);
        if (!usuario.estaAtivo()) {
            throw new RegraNegocioException("Usuário desativado. Reative o usuário antes de reenviar o acesso.");
        }
        if (!usuario.isPrimeiroAcesso()) {
            throw new RegraNegocioException("Este usuário já concluiu o primeiro acesso.");
        }

        String novaSenhaProvisoria = geradorSenhaService.gerarSenhaProvisoria();
        LocalDateTime agora = LocalDateTime.now(clock);
        LocalDateTime expiraEm = agora.plusHours(validadeSenhaTemporariaHoras);

        usuario.setSenha(passwordEncoder.encode(novaSenhaProvisoria));
        usuario.setPrimeiroAcesso(true);
        usuario.setSenhaTemporariaExpiraEm(expiraEm);

        Usuario salvo = usuarioRepository.save(usuario);
        boolean emailEnviado = emailService.enviarAcessoProvisorio(salvo.getEmail(), salvo.getNome(), novaSenhaProvisoria, expiraEm);
        String avisoEmail = emailEnviado ? null : "Não foi possível enviar o e-mail com os dados de acesso.";

        return UsuarioMapper.toAcessoDto(salvo, emailEnviado, avisoEmail);
    }

    public UsuarioSessaoDto redefinirSenhaPrimeiroAcesso(String email, RedefinirSenhaPrimeiroAcessoRequest request) {
        Usuario usuario = usuarioRepository.findByEmailIgnoreCase(normalizarEmail(email))
                .orElseThrow(() -> new EntidadeNaoEncontradaException("Usuário autenticado não encontrado."));

        if (!usuario.estaAtivo()) {
            throw new RegraNegocioException("Usuário desativado. Procure a recepção.");
        }
        if (!usuario.isPrimeiroAcesso()) {
            throw new RegraNegocioException("A troca obrigatória de senha no primeiro acesso não está pendente.");
        }
        if (usuario.isSenhaTemporariaExpirada(LocalDateTime.now(clock))) {
            throw new SenhaProvisoriaExpiradaException("Sua senha provisória expirou. Solicite um novo acesso à recepção.");
        }
        if (!passwordEncoder.matches(request.senhaAtual(), usuario.getSenha())) {
            throw new RegraNegocioException("Senha provisória atual inválida.");
        }
        if (!request.novaSenha().equals(request.confirmacaoSenha())) {
            throw new RegraNegocioException("A confirmação da nova senha não confere.");
        }

        geradorSenhaService.validarPoliticaSenha(request.novaSenha());

        if (passwordEncoder.matches(request.novaSenha(), usuario.getSenha())) {
            throw new RegraNegocioException("A nova senha deve ser diferente da senha provisória.");
        }

        usuario.setSenha(passwordEncoder.encode(request.novaSenha()));
        usuario.setPrimeiroAcesso(false);
        usuario.setSenhaTemporariaExpiraEm(null);

        Usuario salvo = usuarioRepository.save(usuario);
        return UsuarioMapper.toSessaoDto(salvo);
    }

    public Usuario atualizar(UsuarioAtualizacaoRequest request, Long id) {
        Usuario existente = buscarExistente(id);

        if (request.nome() != null) {
            if (request.nome().isBlank()) {
                throw new RegraNegocioException("Nome não pode ser vazio.");
            }
            existente.setNome(request.nome().trim());
        }

        if (request.cpf() != null) {
            String cpfLimpo = higienizarCpf(request.cpf());
            if (cpfLimpo.isBlank()) {
                throw new RegraNegocioException("CPF não pode ser vazio.");
            }
            if (usuarioRepository.existsByCpfAndIdUsuarioNot(cpfLimpo, id)) {
                throw new CpfDuplicadoException("Já existe um usuário com este CPF.");
            }
            existente.setCpf(cpfLimpo);
        }

        if (request.email() != null) {
            String emailNormalizado = normalizarEmail(request.email());
            if (emailNormalizado.isBlank()) {
                throw new RegraNegocioException("E-mail não pode ser vazio.");
            }
            if (usuarioRepository.existsByEmailIgnoreCaseAndIdUsuarioNot(emailNormalizado, id)) {
                throw new EmailDuplicadoException("Já existe um usuário com este e-mail.");
            }
            existente.setEmail(emailNormalizado);
        }

        if (request.fkPerfil() != null) {
            Perfil perfilAtual = existente.getPerfil();
            Perfil novoPerfil = buscarPerfilPermitido(request.fkPerfil(), perfilAtual);
            existente.setPerfil(novoPerfil);
        }

        Perfil perfilFinal = existente.getPerfil();
        if (isDentista(perfilFinal)) {
            String croCandidato = request.cro() != null ? request.cro() : existente.getCro();
            existente.setCro(validarECoercerCro(perfilFinal, croCandidato));
        } else {
            existente.setCro(null);
        }

        Usuario salvo = usuarioRepository.save(existente);
        agendaCache.invalidarTudo();
        return salvo;
    }

    private Perfil buscarPerfilPermitido(Integer fkPerfil, Perfil perfilAtual) {
        Perfil perfil = perfilRepository.findById(fkPerfil)
                .orElseThrow(() -> new EntidadeNaoEncontradaException("Perfil de id: %d não encontrado".formatted(fkPerfil)));

        boolean mesmoPerfilAtual = perfilAtual != null && perfilAtual.getIdPerfil() != null
                && perfilAtual.getIdPerfil().equals(perfil.getIdPerfil());
        if (!mesmoPerfilAtual && !isPerfilGerenciavel(perfil)) {
            throw new RegraNegocioException("Cadastro permitido apenas para os perfis Dentista e Recepcionista.");
        }
        return perfil;
    }

    private static boolean isPerfilGerenciavel(Perfil perfil) {
        if (perfil == null || perfil.getNome() == null) {
            return false;
        }
        String nome = perfil.getNome().trim().toUpperCase(Locale.ROOT);
        return PERFIL_DENTISTA.equals(nome) || PERFIL_RECEPCIONISTA.equals(nome);
    }

    private static boolean isDentista(Perfil perfil) {
        return perfil != null && perfil.getNome() != null
                && PERFIL_DENTISTA.equalsIgnoreCase(perfil.getNome().trim());
    }

    private static String validarECoercerCro(Perfil perfil, String croBruto) {
        if (!isDentista(perfil)) {
            return null;
        }
        String cro = croBruto != null ? croBruto.trim() : null;
        if (cro == null || cro.isBlank() || CRO_PLACEHOLDERS.contains(cro.toUpperCase(Locale.ROOT))) {
            throw new RegraNegocioException("CRO é obrigatório para dentistas");
        }
        return cro;
    }

    private static String normalizarEmail(String email) {
        return email != null ? email.trim().toLowerCase(Locale.ROOT) : "";
    }

    private static String higienizarCpf(String cpf) {
        return cpf != null ? cpf.replaceAll("\\D", "") : "";
    }

    private Usuario buscarExistente(Long id) {
        return usuarioRepository.findById(id)
                .orElseThrow(() -> new EntidadeNaoEncontradaException("Usuario de id: %d não encontrado".formatted(id)));
    }

    private static PageRequest paginacaoOrdenadaPorNome(Pageable pageable) {
        Sort sort = pageable.getSort().isSorted()
                ? pageable.getSort()
                : Sort.by(Sort.Direction.ASC, "nome");
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), sort);
    }
}
