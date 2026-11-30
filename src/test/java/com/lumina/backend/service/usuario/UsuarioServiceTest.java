package com.lumina.backend.service.usuario;

import com.lumina.backend.dto.usuario.DesativacaoPreviewResponse;
import com.lumina.backend.dto.usuario.RedefinirSenhaPrimeiroAcessoRequest;
import com.lumina.backend.dto.usuario.UsuarioAcessoResponse;
import com.lumina.backend.dto.usuario.UsuarioAtualizacaoRequest;
import com.lumina.backend.dto.usuario.UsuarioCadastroRequest;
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
import com.lumina.backend.service.email.EmailService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class UsuarioServiceTest {

    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    private static final Clock RELOGIO_FIXO = Clock.fixed(
            ZonedDateTime.of(2026, 11, 22, 10, 0, 0, 0, ZONA).toInstant(), ZONA);

    @Mock
    UsuarioRepository usuarioRepository;
    @Mock
    PerfilRepository perfilRepository;
    @Mock
    ConsultaRepository consultaRepository;
    @Mock
    AuthenticationManager authenticationManager;
    @Mock
    GerenciadorTokenJwt gerenciadorTokenJwt;
    @Mock
    PasswordEncoder passwordEncoder;
    @Mock
    GeradorSenhaService geradorSenhaService;
    @Mock
    EmailService emailService;

    UsuarioService usuarioService;

    @BeforeEach
    void setUp() {
        usuarioService = new UsuarioService(
                usuarioRepository,
                perfilRepository,
                consultaRepository,
                authenticationManager,
                gerenciadorTokenJwt,
                passwordEncoder,
                geradorSenhaService,
                emailService,
                RELOGIO_FIXO,
                72L
        );
    }

    @AfterEach
    void limparContextoDeSeguranca() {
        SecurityContextHolder.clearContext();
    }

    private Usuario criarUsuarioModel(Long id, String email) {
        return new Usuario(id, "Ana", "52998224725", email, "hashAtual",
                new Perfil(2, "Dentista"), "SP-CD-123", true);
    }

    @Nested
    class TesteUsuarioService {

        @Test
        @DisplayName("1.1 Deve cadastrar dentista gerando senha provisória, hash, primeiroAcesso=true e enviando e-mail")
        void deveCadastrarDentistaComSucesso() {
            UsuarioCadastroRequest request = UsuarioCadastroRequest.builder()
                    .nome("Dra. Ana")
                    .cpf("529.982.247-25")
                    .email("ANA@Lumina.com")
                    .fkPerfil(2)
                    .cro("SP-CD-999")
                    .build();

            when(usuarioRepository.existsByEmailIgnoreCase("ana@lumina.com")).thenReturn(false);
            when(usuarioRepository.existsByCpf("52998224725")).thenReturn(false);
            when(perfilRepository.findById(2)).thenReturn(Optional.of(new Perfil(2, "Dentista")));
            when(geradorSenhaService.gerarSenhaProvisoria()).thenReturn("Tmp@123456Ab");
            when(passwordEncoder.encode("Tmp@123456Ab")).thenReturn("hashProvisorio");
            when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> {
                Usuario u = inv.getArgument(0);
                u.setIdUsuario(10L);
                return u;
            });
            when(emailService.enviarAcessoProvisorio(
                    eq("ana@lumina.com"), eq("Dra. Ana"), eq("Tmp@123456Ab"),
                    eq(LocalDateTime.of(2026, 11, 25, 10, 0))))
                    .thenReturn(true);

            UsuarioAcessoResponse resp = usuarioService.cadastrar(request);

            assertThat(resp.idUsuario()).isEqualTo(10L);
            assertThat(resp.email()).isEqualTo("ana@lumina.com");
            assertThat(resp.cpf()).isEqualTo("52998224725");
            assertThat(resp.cpfMascarado()).isEqualTo("***.982.247-**");
            assertThat(resp.ativo()).isTrue();
            assertThat(resp.primeiroAcesso()).isTrue();
            assertThat(resp.emailEnviado()).isTrue();
            assertThat(resp.avisoEmail()).isNull();
        }

        @Test
        @DisplayName("1.2 Deve cadastrar recepcionista descartando CRO e manter cadastro mesmo se e-mail falhar (RN04/RN10)")
        void deveCadastrarRecepcionistaSemCroETratarFalhaEmail() {
            UsuarioCadastroRequest request = UsuarioCadastroRequest.builder()
                    .nome("Carlos")
                    .cpf("11144477735")
                    .email("carlos@lumina.com")
                    .fkPerfil(3)
                    .cro("N/A")
                    .build();

            when(usuarioRepository.existsByEmailIgnoreCase("carlos@lumina.com")).thenReturn(false);
            when(usuarioRepository.existsByCpf("11144477735")).thenReturn(false);
            when(perfilRepository.findById(3)).thenReturn(Optional.of(new Perfil(3, "Recepcionista")));
            when(geradorSenhaService.gerarSenhaProvisoria()).thenReturn("Tmp@123456Ab");
            when(passwordEncoder.encode("Tmp@123456Ab")).thenReturn("hash");
            when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> {
                Usuario u = inv.getArgument(0);
                u.setIdUsuario(11L);
                return u;
            });
            when(emailService.enviarAcessoProvisorio(any(), any(), any(), any())).thenReturn(false);

            UsuarioAcessoResponse resp = usuarioService.cadastrar(request);

            assertThat(resp.cro()).isNull();
            assertThat(resp.emailEnviado()).isFalse();
            assertThat(resp.avisoEmail()).contains("não foi possível enviar o e-mail");
            verify(usuarioRepository).save(argThat(u -> u.getCro() == null && u.isPrimeiroAcesso()));
        }

        @Test
        @DisplayName("1.3 Deve rejeitar cadastro de dentista sem CRO ou com placeholder")
        void deveRejeitarDentistaSemCro() {
            UsuarioCadastroRequest request = UsuarioCadastroRequest.builder()
                    .nome("Dra. Ana")
                    .cpf("52998224725")
                    .email("ana@lumina.com")
                    .fkPerfil(2)
                    .cro("N/A")
                    .build();

            when(usuarioRepository.existsByEmailIgnoreCase("ana@lumina.com")).thenReturn(false);
            when(usuarioRepository.existsByCpf("52998224725")).thenReturn(false);
            when(perfilRepository.findById(2)).thenReturn(Optional.of(new Perfil(2, "Dentista")));

            RegraNegocioException ex = assertThrows(RegraNegocioException.class,
                    () -> usuarioService.cadastrar(request));
            assertThat(ex.getMessage()).isEqualTo("CRO é obrigatório para dentistas");
            verify(usuarioRepository, never()).save(any());
        }

        @Test
        @DisplayName("1.4 Deve rejeitar cadastro de perfil Admin ou duplicidade de e-mail/CPF")
        void deveRejeitarDuplicidadeEPerfilAdmin() {
            UsuarioCadastroRequest reqEmailDup = UsuarioCadastroRequest.builder()
                    .nome("Ana").cpf("52998224725").email("ana@lumina.com").fkPerfil(2).cro("SP-1").build();
            when(usuarioRepository.existsByEmailIgnoreCase("ana@lumina.com")).thenReturn(true);
            assertThrows(EmailDuplicadoException.class, () -> usuarioService.cadastrar(reqEmailDup));

            when(usuarioRepository.existsByEmailIgnoreCase("ana@lumina.com")).thenReturn(false);
            when(usuarioRepository.existsByCpf("52998224725")).thenReturn(true);
            assertThrows(CpfDuplicadoException.class, () -> usuarioService.cadastrar(reqEmailDup));

            UsuarioCadastroRequest reqAdmin = UsuarioCadastroRequest.builder()
                    .nome("Admin").cpf("52998224725").email("adm@lumina.com").fkPerfil(1).build();
            when(usuarioRepository.existsByEmailIgnoreCase("adm@lumina.com")).thenReturn(false);
            when(usuarioRepository.existsByCpf("52998224725")).thenReturn(false);
            when(perfilRepository.findById(1)).thenReturn(Optional.of(new Perfil(1, "Admin")));
            assertThrows(RegraNegocioException.class, () -> usuarioService.cadastrar(reqAdmin));
        }

        @Test
        @DisplayName("1.5 Deve listar usuários com filtros de perfil, status e termo (texto + dígitos)")
        void deveRetornarPaginaDeUsuariosComFiltros() {
            Pageable pageable = PageRequest.of(0, 6, Sort.by(Sort.Direction.ASC, "nome"));
            Page<Usuario> pagina = new PageImpl<>(List.of(criarUsuarioModel(1L, "ana@email.com")), pageable, 1);
            when(usuarioRepository.buscarComFiltros(2, true, "529.982", "529982", pageable)).thenReturn(pagina);

            Page<Usuario> resultado = usuarioService.listarPaginado(2, null, " 529.982 ", true, PageRequest.of(0, 6));

            assertThat(resultado.getTotalElements()).isEqualTo(1);
            verify(usuarioRepository).buscarComFiltros(2, true, "529.982", "529982", pageable);
        }

        @Test
        @DisplayName("1.6 Deve autenticar e retornar primeiroAcesso no token DTO")
        void deveRetornarTokenQuandoCredenciaisValidas() {
            Usuario usuario = criarUsuarioModel(1L, "ana@email.com");
            usuario.setPrimeiroAcesso(true);
            Authentication authMock = mock(Authentication.class);

            when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                    .thenReturn(authMock);
            when(usuarioRepository.findByEmailIgnoreCase("ana@email.com")).thenReturn(Optional.of(usuario));
            when(gerenciadorTokenJwt.generateToken(authMock)).thenReturn("token.jwt.mockado");

            UsuarioTokenDto resultado = usuarioService.autenticar(usuario);

            assertThat(resultado).isNotNull();
            assertThat(resultado.token()).isEqualTo("token.jwt.mockado");
            assertThat(resultado.email()).isEqualTo("ana@email.com");
            assertThat(resultado.primeiroAcesso()).isTrue();
        }

        @Test
        @DisplayName("1.7 Deve lançar exceção caso e-mail não cadastrado ou senha inválida na autenticação")
        void deveFalharAutenticacaoInvalida() {
            Usuario usuario = criarUsuarioModel(1L, "naocadastrado@email.com");
            Authentication authMock = mock(Authentication.class);

            when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                    .thenReturn(authMock);
            when(usuarioRepository.findByEmailIgnoreCase("naocadastrado@email.com")).thenReturn(Optional.empty());

            ResponseStatusException excecao = assertThrows(
                    ResponseStatusException.class,
                    () -> usuarioService.autenticar(usuario)
            );
            assertThat(excecao.getStatusCode().value()).isEqualTo(404);

            when(authenticationManager.authenticate(any(UsernamePasswordAuthenticationToken.class)))
                    .thenThrow(new BadCredentialsException("Credenciais inválidas"));
            assertThrows(BadCredentialsException.class, () -> usuarioService.autenticar(new Usuario()));
        }

        @Test
        @DisplayName("1.8 Deve desativar logicamente preenchendo dataDesativacao e impedir auto-desativação")
        void deveDesativarEBloquearAutoDesativacao() {
            Usuario alvo = criarUsuarioModel(1L, "ana@email.com");
            when(usuarioRepository.findById(1L)).thenReturn(Optional.of(alvo));

            assertThrows(RegraNegocioException.class,
                    () -> usuarioService.desativar(1L, "ANA@email.com"));
            verify(usuarioRepository, never()).save(any());

            usuarioService.desativar(1L, "recepcao@lumina.com");
            assertThat(alvo.getAtivo()).isFalse();
            assertThat(alvo.getDataDesativacao()).isEqualTo(LocalDateTime.of(2026, 11, 22, 10, 0));
            verify(usuarioRepository).save(alvo);
        }

        @Test
        @DisplayName("1.9 Deve consultar preview de consultas futuras para dentista e reativar usuário")
        void deveObterPreviewDesativacaoEReativar() {
            Usuario dentista = criarUsuarioModel(2L, "dent@lumina.com");
            dentista.setAtivo(false);
            dentista.setDataDesativacao(LocalDateTime.of(2026, 11, 20, 9, 0));

            when(usuarioRepository.findById(2L)).thenReturn(Optional.of(dentista));
            when(consultaRepository.countConsultasFuturasAtivasPorDentista(
                    eq(2L), eq(LocalDateTime.now(RELOGIO_FIXO).toLocalDate()),
                    eq(LocalDateTime.now(RELOGIO_FIXO).toLocalTime())))
                    .thenReturn(4L);

            DesativacaoPreviewResponse preview = usuarioService.obterPreviewDesativacao(2L);
            assertThat(preview.consultasFuturas()).isEqualTo(4L);

            usuarioService.reativar(2L);
            assertThat(dentista.getAtivo()).isTrue();
            assertThat(dentista.getDataDesativacao()).isNull();
            verify(usuarioRepository).save(dentista);
        }

        @Test
        @DisplayName("1.10 Deve reenviar acesso gerando nova senha provisória e validando status")
        void deveReenviarAcesso() {
            Usuario pendente = criarUsuarioModel(3L, "novo@lumina.com");
            pendente.setPrimeiroAcesso(true);
            pendente.setSenha("hashAntigo");

            when(usuarioRepository.findById(3L)).thenReturn(Optional.of(pendente));
            when(geradorSenhaService.gerarSenhaProvisoria()).thenReturn("NovaTmp@1234");
            when(passwordEncoder.encode("NovaTmp@1234")).thenReturn("hashNovo");
            when(usuarioRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
            when(emailService.enviarAcessoProvisorio(any(), any(), eq("NovaTmp@1234"), any())).thenReturn(true);

            UsuarioAcessoResponse resp = usuarioService.reenviarAcesso(3L);
            assertThat(resp.emailEnviado()).isTrue();
            assertThat(pendente.getSenha()).isEqualTo("hashNovo");
            assertThat(pendente.getSenhaTemporariaExpiraEm()).isEqualTo(LocalDateTime.of(2026, 11, 25, 10, 0));

            pendente.setPrimeiroAcesso(false);
            assertThrows(RegraNegocioException.class, () -> usuarioService.reenviarAcesso(3L));

            pendente.setAtivo(false);
            assertThrows(RegraNegocioException.class, () -> usuarioService.reenviarAcesso(3L));
        }

        @Test
        @DisplayName("1.11 Deve redefinir senha no primeiro acesso validando atual, expiração, política e diferença")
        void deveRedefinirSenhaPrimeiroAcesso() {
            Usuario usuario = criarUsuarioModel(4L, "novo@lumina.com");
            usuario.setPrimeiroAcesso(true);
            usuario.setSenha("hashProvisorio");
            usuario.setSenhaTemporariaExpiraEm(LocalDateTime.of(2026, 11, 25, 10, 0));

            when(usuarioRepository.findByEmailIgnoreCase("novo@lumina.com")).thenReturn(Optional.of(usuario));
            when(passwordEncoder.matches("Tmp@123456Ab", "hashProvisorio")).thenReturn(true);
            when(passwordEncoder.matches("Definitiva@2026", "hashProvisorio")).thenReturn(false);
            when(passwordEncoder.encode("Definitiva@2026")).thenReturn("hashDefinitivo");
            when(usuarioRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            RedefinirSenhaPrimeiroAcessoRequest req = new RedefinirSenhaPrimeiroAcessoRequest(
                    "Tmp@123456Ab", "Definitiva@2026", "Definitiva@2026");

            UsuarioSessaoDto sessao = usuarioService.redefinirSenhaPrimeiroAcesso("novo@lumina.com", req);

            assertThat(sessao.primeiroAcesso()).isFalse();
            assertThat(usuario.getSenha()).isEqualTo("hashDefinitivo");
            assertThat(usuario.getSenhaTemporariaExpiraEm()).isNull();
            verify(geradorSenhaService).validarPoliticaSenha("Definitiva@2026");
        }

        @Test
        @DisplayName("1.12 Deve rejeitar troca de primeiro acesso se expirada, senha igual à provisória ou confirmação divergente")
        void deveRejeitarTrocaPrimeiroAcessoInvalida() {
            Usuario usuario = criarUsuarioModel(4L, "novo@lumina.com");
            usuario.setPrimeiroAcesso(true);
            usuario.setSenha("hashProvisorio");
            usuario.setSenhaTemporariaExpiraEm(LocalDateTime.of(2026, 11, 22, 9, 0));

            when(usuarioRepository.findByEmailIgnoreCase("novo@lumina.com")).thenReturn(Optional.of(usuario));

            RedefinirSenhaPrimeiroAcessoRequest req = new RedefinirSenhaPrimeiroAcessoRequest(
                    "Tmp@123", "Nova@1234", "Nova@1234");
            assertThrows(SenhaProvisoriaExpiradaException.class,
                    () -> usuarioService.redefinirSenhaPrimeiroAcesso("novo@lumina.com", req));

            usuario.setSenhaTemporariaExpiraEm(LocalDateTime.of(2026, 11, 25, 10, 0));
            when(passwordEncoder.matches("Tmp@123", "hashProvisorio")).thenReturn(true);
            assertThrows(RegraNegocioException.class,
                    () -> usuarioService.redefinirSenhaPrimeiroAcesso("novo@lumina.com",
                            new RedefinirSenhaPrimeiroAcessoRequest("Tmp@123", "Nova@1234", "Diferente@1234")));

            when(passwordEncoder.matches("Tmp@123", "hashProvisorio")).thenReturn(true);
            assertThrows(RegraNegocioException.class,
                    () -> usuarioService.redefinirSenhaPrimeiroAcesso("novo@lumina.com",
                            new RedefinirSenhaPrimeiroAcessoRequest("Tmp@123", "Tmp@123", "Tmp@123")));
        }

        @Test
        @DisplayName("1.13 Deve atualizar dados cadastrais sem alterar senha ou status ativo")
        void deveAtualizarUsuarioSemAlterarSenhaOuStatus() {
            Usuario existente = criarUsuarioModel(1L, "ana@email.com");
            existente.setAtivo(true);
            existente.setPrimeiroAcesso(true);

            when(usuarioRepository.findById(1L)).thenReturn(Optional.of(existente));
            when(usuarioRepository.existsByEmailIgnoreCaseAndIdUsuarioNot("ana.nova@email.com", 1L)).thenReturn(false);
            when(usuarioRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            UsuarioAtualizacaoRequest request = UsuarioAtualizacaoRequest.builder()
                    .nome("Ana Maria")
                    .email("ANA.NOVA@email.com")
                    .build();

            Usuario resultado = usuarioService.atualizar(request, 1L);

            assertThat(resultado.getNome()).isEqualTo("Ana Maria");
            assertThat(resultado.getEmail()).isEqualTo("ana.nova@email.com");
            assertThat(resultado.getSenha()).isEqualTo("hashAtual");
            assertThat(resultado.getAtivo()).isTrue();
            assertThat(resultado.isPrimeiroAcesso()).isTrue();
            verify(passwordEncoder, never()).encode(any());
        }

        @Test
        @DisplayName("1.14 Deve lançar exceção quando atualizar ou buscar ID inexistente")
        void deveTratarIdInexistente() {
            when(usuarioRepository.findById(99L)).thenReturn(Optional.empty());

            assertThrows(EntidadeNaoEncontradaException.class,
                    () -> usuarioService.atualizar(UsuarioAtualizacaoRequest.builder().build(), 99L));
            assertThat(usuarioService.buscarPorId(99L)).isEmpty();
        }
    }
}
