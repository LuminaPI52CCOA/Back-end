package com.lumina.backend.controller;

import com.lumina.backend.dto.usuario.*;
import com.lumina.backend.exception.dto.ErroRespostaDto;
import com.lumina.backend.model.Usuario;
import com.lumina.backend.service.usuario.UsuarioLogadoService;
import com.lumina.backend.service.usuario.UsuarioService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.parameters.RequestBody;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;

@Slf4j
@RestController
@RequestMapping("/usuarios")
@Tag(name = "Usuarios", description = "Endpoints para cadastro e gestao de usuarios do sistema Lumina")
public class UsuarioController {

    // Nome do cookie — definido em um só lugar para evitar typos
    public static final String COOKIE_NOME = "authToken";

    @Value("${jwt.validity}")
    private long jwtValidity;

    @Value("${jwt.cookie.secure:false}")
    private boolean cookieSecure;

    private final UsuarioService service;
    private final UsuarioLogadoService usuarioLogadoService;

    public UsuarioController(UsuarioService service, UsuarioLogadoService usuarioLogadoService) {
        this.service = service;
        this.usuarioLogadoService = usuarioLogadoService;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPCIONISTA')")
    @Operation(
            summary = "Cadastra um novo usuario com senha provisoria",
            description = "Recebe os dados do usuario (sem senha), gera senha provisoria aleatoria, persiste o hash, "
                    + "marca primeiroAcesso=true e envia os dados de acesso por e-mail."
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "201", description = "Usuario cadastrado com sucesso",
                    content = @Content(schema = @Schema(implementation = UsuarioAcessoResponse.class))),
            @ApiResponse(responseCode = "400", description = "Dados invalidos ou regra de negocio violada (ex.: CRO obrigatorio para dentista)",
                    content = @Content(schema = @Schema(implementation = ErroRespostaDto.class))),
            @ApiResponse(responseCode = "401", description = "Nao autenticado", content = @Content),
            @ApiResponse(responseCode = "403", description = "Perfil sem permissao", content = @Content),
            @ApiResponse(responseCode = "404", description = "Perfil nao encontrado",
                    content = @Content(schema = @Schema(implementation = ErroRespostaDto.class))),
            @ApiResponse(responseCode = "409", description = "E-mail ou CPF ja cadastrado",
                    content = @Content(schema = @Schema(implementation = ErroRespostaDto.class)))
    })
    public ResponseEntity<UsuarioAcessoResponse> cadastrarUsuarios(
            @RequestBody(description = "Dados de cadastro do usuario", required = true,
                    content = @Content(schema = @Schema(implementation = UsuarioCadastroRequest.class)))
            @org.springframework.web.bind.annotation.RequestBody @Valid UsuarioCadastroRequest usuario) {

        UsuarioAcessoResponse cadastrado = service.cadastrar(usuario);
        log.info("AUDIT: Usuario [{}] cadastrou o usuario ID [{}] (emailEnviado={})",
                obterEmailAutenticadoOuAnonimo(), cadastrado.idUsuario(), cadastrado.emailEnviado());

        return ResponseEntity.status(201).body(cadastrado);
    }

    @PostMapping("/login")
    @Operation(
            summary = "Autentica usuario",
            description = "Valida credenciais, cria sessao com cookie HttpOnly e retorna dados basicos da sessao incluindo primeiroAcesso."
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Login realizado com sucesso",
                    content = @Content(schema = @Schema(implementation = UsuarioSessaoDto.class))),
            @ApiResponse(responseCode = "400", description = "Requisicao invalida",
                    content = @Content(schema = @Schema(implementation = ErroRespostaDto.class))),
            @ApiResponse(responseCode = "401", description = "Credenciais invalidas",
                    content = @Content(schema = @Schema(implementation = ErroRespostaDto.class))),
            @ApiResponse(responseCode = "403", description = "Usuario desativado ou senha provisoria expirada",
                    content = @Content(schema = @Schema(implementation = ErroRespostaDto.class)))
    })
    public ResponseEntity<UsuarioSessaoDto> login(
            @RequestBody(description = "Credenciais de autenticacao", required = true,
                    content = @Content(schema = @Schema(implementation = UsuarioLoginDto.class)))
            @Valid @org.springframework.web.bind.annotation.RequestBody UsuarioLoginDto usuarioLoginDto,
            HttpServletResponse response) {

        final Usuario usuario = UsuarioMapper.of(usuarioLoginDto);

        // autenticar() gera o token internamente — precisamos dele apenas para o cookie
        UsuarioTokenDto autenticado = this.service.autenticar(usuario);

        // Token vai para o cookie HttpOnly — inacessível ao JavaScript (proteção XSS)
        ResponseCookie cookie = ResponseCookie.from(COOKIE_NOME, autenticado.token())
                .httpOnly(true)                          // inacessível ao JavaScript
                .secure(cookieSecure)                    // true em produção (exige HTTPS)
                .sameSite("Strict")                      // bloqueia envio cross-site (mitiga CSRF)
                .path("/")                               // valido para toda a aplicacao
                .maxAge(Duration.ofSeconds(jwtValidity)) // expira junto com o token JWT
                .build();

        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());

        // Body retorna apenas dados de sessão — sem o token
        UsuarioSessaoDto sessao = UsuarioMapper.ofSessao(autenticado);
        log.info("AUDIT: Usuario [{}] autenticado com sucesso (primeiroAcesso={})",
                autenticado.email(), autenticado.primeiroAcesso());
        return ResponseEntity.ok(sessao);
    }

    @PostMapping("/logout")
    @Operation(
            summary = "Encerra sessao do usuario",
            description = "Remove o cookie de autenticacao atual e finaliza a sessao no cliente."
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "Logout realizado com sucesso", content = @Content)
    })
    public ResponseEntity<Void> logout(HttpServletResponse response) {
        log.info("AUDIT: Usuario [{}] realizou logout", obterEmailAutenticadoOuAnonimo());

        ResponseCookie cookie = ResponseCookie.from(COOKIE_NOME, "")
                .httpOnly(true)
                .secure(cookieSecure)
                .sameSite("Strict")
                .path("/")
                .maxAge(0)  // maxAge=0 instrui o browser a deletar o cookie imediatamente
                .build();

        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());

        return ResponseEntity.noContent().build();
    }

    @PostMapping("/primeiro-acesso/senha")
    @PreAuthorize("isAuthenticated()")
    @Operation(
            summary = "Redefine senha no primeiro acesso",
            description = "Permite que o usuario autenticado com primeiroAcesso=true troque a senha provisoria por uma senha definitiva."
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Senha redefinida com sucesso",
                    content = @Content(schema = @Schema(implementation = UsuarioSessaoDto.class))),
            @ApiResponse(responseCode = "400", description = "Senha atual invalida, politica nao atendida ou confirmacao divergente",
                    content = @Content(schema = @Schema(implementation = ErroRespostaDto.class))),
            @ApiResponse(responseCode = "401", description = "Nao autenticado", content = @Content),
            @ApiResponse(responseCode = "403", description = "Senha provisoria expirada",
                    content = @Content(schema = @Schema(implementation = ErroRespostaDto.class))),
            @ApiResponse(responseCode = "404", description = "Usuario nao encontrado",
                    content = @Content(schema = @Schema(implementation = ErroRespostaDto.class)))
    })
    public ResponseEntity<UsuarioSessaoDto> redefinirSenhaPrimeiroAcesso(
            @RequestBody(description = "Senha provisoria atual e nova senha definitiva", required = true,
                    content = @Content(schema = @Schema(implementation = RedefinirSenhaPrimeiroAcessoRequest.class)))
            @Valid @org.springframework.web.bind.annotation.RequestBody RedefinirSenhaPrimeiroAcessoRequest request) {

        String emailLogado = obterEmailAutenticadoOuAnonimo();
        UsuarioSessaoDto sessao = service.redefinirSenhaPrimeiroAcesso(emailLogado, request);
        log.info("AUDIT: Usuario [{}] concluiu a troca de senha de primeiro acesso", emailLogado);
        return ResponseEntity.ok(sessao);
    }

    @GetMapping
    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPCIONISTA')")
    @Operation(
            summary = "Lista usuarios com filtros e paginacao em offset",
            description = "Retorna a pagina de usuarios cadastrados com filtros opcionais por perfil, status (ativo) "
                    + "e termo de busca (nome, e-mail ou CPF). Caso nao existam registros, retorna 204."
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Pagina de usuarios retornada com sucesso",
                    content = @Content(schema = @Schema(implementation = UsuarioResponse.class))),
            @ApiResponse(responseCode = "204", description = "Nao ha usuarios cadastrados", content = @Content),
            @ApiResponse(responseCode = "401", description = "Nao autenticado", content = @Content),
            @ApiResponse(responseCode = "403", description = "Perfil sem permissao", content = @Content)
    })
    public ResponseEntity<Page<UsuarioResponse>> listarUsuarios(
            @Parameter(description = "ID do perfil para filtrar (ex: 2 para Dentista)", example = "2")
            @RequestParam(required = false) Integer fkPerfil,
            @Parameter(description = "Nome parcial para busca (compatibilidade)", example = "Ana")
            @RequestParam(required = false) String nome,
            @Parameter(description = "Termo parcial para busca por nome, e-mail ou CPF", example = "ana.souza")
            @RequestParam(required = false) String termo,
            @Parameter(description = "Filtro de status ativo/inativo", example = "true")
            @RequestParam(required = false) Boolean ativo,
            @PageableDefault(page = 0, size = 6, sort = "nome", direction = Sort.Direction.ASC)
            Pageable pageable) {
        Page<Usuario> usuarios = service.listarPaginado(fkPerfil, nome, termo, ativo, pageable);
        if (usuarios.isEmpty()) {
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.status(200).body(usuarios.map(UsuarioMapper::toDto));
    }

    @GetMapping("/dentistas")
    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPCIONISTA')")
    @Operation(
            summary = "Lista dentistas ativos para selecao",
            description = "Retorna somente usuarios ativos com perfil DENTISTA, com resposta minima (id, nome e CRO), "
                    + "busca parcial por nome e paginacao. Caso nao existam registros, retorna 204."
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Pagina de dentistas retornada com sucesso",
                    content = @Content(schema = @Schema(implementation = DentistaOpcaoResponse.class))),
            @ApiResponse(responseCode = "204", description = "Nenhum dentista encontrado", content = @Content),
            @ApiResponse(responseCode = "401", description = "Nao autenticado", content = @Content),
            @ApiResponse(responseCode = "403", description = "Sem permissao", content = @Content)
    })
    public ResponseEntity<Page<DentistaOpcaoResponse>> listarDentistasAtivos(
            @Parameter(description = "Nome parcial para busca", example = "Ana")
            @RequestParam(required = false) String nome,
            @PageableDefault(page = 0, size = 20, sort = "nome", direction = Sort.Direction.ASC)
            Pageable pageable) {
        Page<Usuario> dentistas = service.listarDentistasAtivos(nome, pageable);
        if (dentistas.isEmpty()) {
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.ok(dentistas.map(DentistaOpcaoResponse::of));
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'DENTISTA', 'RECEPCIONISTA')")
    @Operation(
            summary = "Busca usuario por ID",
            description = "Retorna os dados do usuario correspondente ao identificador informado."
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Usuario encontrado",
                    content = @Content(schema = @Schema(implementation = UsuarioResponse.class))),
            @ApiResponse(responseCode = "401", description = "Nao autenticado", content = @Content),
            @ApiResponse(responseCode = "403", description = "Sem permissao", content = @Content),
            @ApiResponse(responseCode = "404", description = "Usuario nao encontrado", content = @Content)
    })
    public ResponseEntity<UsuarioResponse> buscarPorId(
            @Parameter(description = "ID do usuario", example = "1") @PathVariable Long id) {
        return service.buscarPorId(id)
                .map(UsuarioMapper::toDto)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    @GetMapping("/{id}/desativacao-preview")
    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPCIONISTA')")
    @Operation(
            summary = "Consulta previa de impacto da desativacao",
            description = "Retorna a quantidade de consultas futuras ativas do dentista para exibicao de alerta antes da confirmacao."
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Previa retornada com sucesso",
                    content = @Content(schema = @Schema(implementation = DesativacaoPreviewResponse.class))),
            @ApiResponse(responseCode = "401", description = "Nao autenticado", content = @Content),
            @ApiResponse(responseCode = "403", description = "Sem permissao", content = @Content),
            @ApiResponse(responseCode = "404", description = "Usuario nao encontrado",
                    content = @Content(schema = @Schema(implementation = ErroRespostaDto.class)))
    })
    public ResponseEntity<DesativacaoPreviewResponse> obterPreviewDesativacao(
            @Parameter(description = "ID do usuario", example = "2") @PathVariable Long id) {
        return ResponseEntity.ok(service.obterPreviewDesativacao(id));
    }

    @PatchMapping("/{id}/desativar")
    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPCIONISTA')")
    @Operation(
            summary = "Desativa usuario logicamente por ID",
            description = "Realiza a inativacao logica do usuario (ativo=false, preenche dataDesativacao) e impede auto-desativacao."
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "Usuario desativado com sucesso", content = @Content),
            @ApiResponse(responseCode = "400", description = "Tentativa de auto-desativacao",
                    content = @Content(schema = @Schema(implementation = ErroRespostaDto.class))),
            @ApiResponse(responseCode = "401", description = "Nao autenticado", content = @Content),
            @ApiResponse(responseCode = "403", description = "Sem permissao", content = @Content),
            @ApiResponse(responseCode = "404", description = "Usuario nao encontrado",
                    content = @Content(schema = @Schema(implementation = ErroRespostaDto.class)))
    })
    public ResponseEntity<Void> desativarUsuario(
            @Parameter(description = "ID do usuario", example = "1") @PathVariable Long id) {
        String usuarioLogado = obterEmailAutenticadoOuAnonimo();
        service.desativar(id, usuarioLogado);
        log.info("AUDIT: Usuario [{}] desativou o usuario ID [{}]", usuarioLogado, id);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/reativar")
    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPCIONISTA')")
    @Operation(
            summary = "Reativa usuario por ID",
            description = "Restaura o acesso do usuario desativado (ativo=true, limpa dataDesativacao)."
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "Usuario reativado com sucesso", content = @Content),
            @ApiResponse(responseCode = "401", description = "Nao autenticado", content = @Content),
            @ApiResponse(responseCode = "403", description = "Sem permissao", content = @Content),
            @ApiResponse(responseCode = "404", description = "Usuario nao encontrado",
                    content = @Content(schema = @Schema(implementation = ErroRespostaDto.class)))
    })
    public ResponseEntity<Void> reativarUsuario(
            @Parameter(description = "ID do usuario", example = "1") @PathVariable Long id) {
        service.reativar(id);
        log.info("AUDIT: Usuario [{}] reativou o usuario ID [{}]", obterEmailAutenticadoOuAnonimo(), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/reenviar-acesso")
    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPCIONISTA')")
    @Operation(
            summary = "Reenvia acesso provisorio por e-mail",
            description = "Gera nova senha provisoria (invalidando a anterior), renova a validade e envia novo e-mail."
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Nova senha provisoria gerada e processo de envio executado",
                    content = @Content(schema = @Schema(implementation = UsuarioAcessoResponse.class))),
            @ApiResponse(responseCode = "400", description = "Usuario inativo ou nao esta pendente de primeiro acesso",
                    content = @Content(schema = @Schema(implementation = ErroRespostaDto.class))),
            @ApiResponse(responseCode = "401", description = "Nao autenticado", content = @Content),
            @ApiResponse(responseCode = "403", description = "Sem permissao", content = @Content),
            @ApiResponse(responseCode = "404", description = "Usuario nao encontrado",
                    content = @Content(schema = @Schema(implementation = ErroRespostaDto.class)))
    })
    public ResponseEntity<UsuarioAcessoResponse> reenviarAcesso(
            @Parameter(description = "ID do usuario", example = "1") @PathVariable Long id) {
        UsuarioAcessoResponse resposta = service.reenviarAcesso(id);
        log.info("AUDIT: Usuario [{}] reenviou acesso provisorio para usuario ID [{}] (emailEnviado={})",
                obterEmailAutenticadoOuAnonimo(), id, resposta.emailEnviado());
        return ResponseEntity.ok(resposta);
    }

    /**
     * Mantido temporariamente como alias deprecado para compatibilidade com chamadas legadas.
     */
    @Deprecated
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'RECEPCIONISTA')")
    @Operation(
            summary = "Inativa usuario por ID (deprecado: usar PATCH /usuarios/{id}/desativar)",
            description = "Realiza a inativacao logica do usuario com base no ID informado e retorna 204.",
            deprecated = true
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "204", description = "Usuario inativado com sucesso", content = @Content),
            @ApiResponse(responseCode = "400", description = "Tentativa de auto-desativacao",
                    content = @Content(schema = @Schema(implementation = ErroRespostaDto.class))),
            @ApiResponse(responseCode = "404", description = "Usuario nao encontrado", content = @Content)
    })
    public ResponseEntity<Void> deletarUsuario(
            @Parameter(description = "ID do usuario", example = "1") @PathVariable Long id) {
        String usuarioLogado = obterEmailAutenticadoOuAnonimo();
        service.desativar(id, usuarioLogado);
        log.info("AUDIT: Usuario [{}] inativou o usuario ID [{}]", usuarioLogado, id);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('ADMIN', 'DENTISTA', 'RECEPCIONISTA')")
    @Operation(
            summary = "Atualiza dados cadastrais do usuario por ID",
            description = "Atualiza os dados cadastrais do usuario (sem alterar senha ou status ativo). "
                    + "Dentistas podem atualizar apenas o proprio cadastro sem alterar o perfil."
    )
    @ApiResponses(value = {
            @ApiResponse(responseCode = "200", description = "Usuario atualizado com sucesso",
                    content = @Content(schema = @Schema(implementation = UsuarioResponse.class))),
            @ApiResponse(responseCode = "400", description = "Dados invalidos para atualizacao",
                    content = @Content(schema = @Schema(implementation = ErroRespostaDto.class))),
            @ApiResponse(responseCode = "401", description = "Nao autenticado", content = @Content),
            @ApiResponse(responseCode = "403", description = "Sem permissao para atualizar este usuario", content = @Content),
            @ApiResponse(responseCode = "404", description = "Usuario nao encontrado",
                    content = @Content(schema = @Schema(implementation = ErroRespostaDto.class))),
            @ApiResponse(responseCode = "409", description = "E-mail ou CPF ja cadastrado para outro usuario",
                    content = @Content(schema = @Schema(implementation = ErroRespostaDto.class)))
    })
    public ResponseEntity<UsuarioResponse> atualizar(
            @RequestBody(description = "Dados para atualizacao cadastral do usuario", required = true,
                    content = @Content(schema = @Schema(implementation = UsuarioAtualizacaoRequest.class)))
            @Valid @org.springframework.web.bind.annotation.RequestBody UsuarioAtualizacaoRequest usuario,
            @Parameter(description = "ID do usuario", example = "1") @PathVariable Long id) {
        validarPermissaoAtualizacao(id, usuario);

        Usuario usuarioAtualizado = service.atualizar(usuario, id);
        log.info("AUDIT: Usuario [{}] atualizou dados do usuario ID [{}]", obterEmailAutenticadoOuAnonimo(), id);
        return ResponseEntity.ok(UsuarioMapper.toDto(usuarioAtualizado));
    }

    private void validarPermissaoAtualizacao(Long idAlvo, UsuarioAtualizacaoRequest request) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !isApenasDentista(auth)) {
            return;
        }
        Long idAutenticado = usuarioLogadoService.buscarPorEmail(auth.getName())
                .map(Usuario::getIdUsuario)
                .orElse(null);
        if (idAutenticado == null || !idAutenticado.equals(idAlvo)) {
            throw new AccessDeniedException("Dentista só pode atualizar o próprio cadastro.");
        }
        if (request.fkPerfil() != null) {
            throw new AccessDeniedException("Dentista não pode alterar o próprio perfil.");
        }
    }

    private static boolean isApenasDentista(Authentication auth) {
        boolean temAdminOuRecep = auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()) || "ROLE_RECEPCIONISTA".equals(a.getAuthority()));
        boolean temDentista = auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_DENTISTA".equals(a.getAuthority()));
        return temDentista && !temAdminOuRecep;
    }

    private static String obterEmailAutenticadoOuAnonimo() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        return (auth != null && auth.getName() != null) ? auth.getName() : "ANONYMOUS";
    }
}
