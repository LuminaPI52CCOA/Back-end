package com.lumina.backend.controller.usuario;

import com.lumina.backend.controller.UsuarioController;
import com.lumina.backend.dto.usuario.DesativacaoPreviewResponse;
import com.lumina.backend.dto.usuario.RedefinirSenhaPrimeiroAcessoRequest;
import com.lumina.backend.dto.usuario.UsuarioAcessoResponse;
import com.lumina.backend.dto.usuario.UsuarioAtualizacaoRequest;
import com.lumina.backend.dto.usuario.UsuarioCadastroRequest;
import com.lumina.backend.dto.usuario.UsuarioLoginDto;
import com.lumina.backend.dto.usuario.UsuarioResponse;
import com.lumina.backend.dto.usuario.UsuarioSessaoDto;
import com.lumina.backend.dto.usuario.UsuarioTokenDto;
import com.lumina.backend.exception.EntidadeNaoEncontradaException;
import com.lumina.backend.model.Perfil;
import com.lumina.backend.model.Usuario;
import com.lumina.backend.service.usuario.UsuarioLogadoService;
import com.lumina.backend.service.usuario.UsuarioService;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;

@ExtendWith(MockitoExtension.class)
class UsuarioControllerTest {

    @Mock
    private UsuarioService usuarioService;

    @Mock
    private UsuarioLogadoService usuarioLogadoService;

    @Mock
    private HttpServletResponse httpServletResponse;

    @InjectMocks
    private UsuarioController usuarioController;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private Usuario criarUsuarioDomain(Long id, String nome, String email) {
        return new Usuario(id, nome, "52998224725", email, "encodedPassword",
                new Perfil(2, "Dentista"), "SP-CD-12345", true);
    }

    @Nested
    @DisplayName("1. Teste de cadastro de usuário")
    class CadastrarUsuariosTest {

        @Test
        @DisplayName("1.1 Deve cadastrar usuário sem senha e retornar status 201")
        void deveCadastrarUsuarioComSucesso() {
            UsuarioCadastroRequest request = UsuarioCadastroRequest.builder()
                    .nome("Ana Maria Souza")
                    .cpf("52998224725")
                    .email("ana.souza@lumina.com")
                    .fkPerfil(2)
                    .cro("SP-CD-12345")
                    .build();

            UsuarioAcessoResponse esperado = new UsuarioAcessoResponse(
                    1L, "Ana Maria Souza", "52998224725", "***.982.247-**",
                    "ana.souza@lumina.com", 2, "Dentista", "SP-CD-12345",
                    true, true, true, null);

            Mockito.when(usuarioService.cadastrar(request)).thenReturn(esperado);

            ResponseEntity<UsuarioAcessoResponse> response = usuarioController.cadastrarUsuarios(request);

            Assertions.assertEquals(201, response.getStatusCode().value());
            Assertions.assertNotNull(response.getBody());
            Assertions.assertEquals("Ana Maria Souza", response.getBody().nome());
            Assertions.assertTrue(response.getBody().primeiroAcesso());
            Assertions.assertTrue(response.getBody().emailEnviado());
            Mockito.verify(usuarioService).cadastrar(request);
        }
    }

    @Nested
    @DisplayName("2. Teste de login e primeiro acesso")
    class LoginTest {

        @Test
        @DisplayName("2.1 Deve realizar login retornando primeiroAcesso na sessão")
        void deveRealizarLoginComSucesso() {
            UsuarioLoginDto loginDto = new UsuarioLoginDto("ana.souza@lumina.com", "Senha@123");

            UsuarioTokenDto tokenDto = new UsuarioTokenDto(
                    1L, "Ana Maria Souza", "ana.souza@lumina.com", "DENTISTA", true, "jwt-token-123");

            Mockito.when(usuarioService.autenticar(any(Usuario.class))).thenReturn(tokenDto);

            ResponseEntity<UsuarioSessaoDto> response = usuarioController.login(loginDto, httpServletResponse);

            Assertions.assertEquals(200, response.getStatusCode().value());
            Assertions.assertNotNull(response.getBody());
            Assertions.assertEquals("Ana Maria Souza", response.getBody().nome());
            Assertions.assertTrue(response.getBody().primeiroAcesso());
            Mockito.verify(usuarioService).autenticar(any(Usuario.class));
        }

        @Test
        @DisplayName("2.2 Deve redefinir senha no primeiro acesso do usuário autenticado")
        void deveRedefinirSenhaPrimeiroAcesso() {
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken("ana.souza@lumina.com", null));
            RedefinirSenhaPrimeiroAcessoRequest req = new RedefinirSenhaPrimeiroAcessoRequest(
                    "Tmp@1234", "Definitiva@2026", "Definitiva@2026");
            UsuarioSessaoDto sessao = new UsuarioSessaoDto(1L, "Ana", "ana.souza@lumina.com", "DENTISTA", false);

            Mockito.when(usuarioService.redefinirSenhaPrimeiroAcesso("ana.souza@lumina.com", req))
                    .thenReturn(sessao);

            ResponseEntity<UsuarioSessaoDto> response = usuarioController.redefinirSenhaPrimeiroAcesso(req);

            Assertions.assertEquals(200, response.getStatusCode().value());
            Assertions.assertFalse(response.getBody().primeiroAcesso());
        }
    }

    @Nested
    @DisplayName("3. Teste de logout")
    class LogoutTest {

        @Test
        @DisplayName("3.1 Deve realizar logout com sucesso e retornar status 204")
        void deveRealizarLogoutComSucesso() {
            ResponseEntity<Void> response = usuarioController.logout(httpServletResponse);
            Assertions.assertEquals(204, response.getStatusCode().value());
        }
    }

    @Nested
    @DisplayName("4. Teste de listagem paginada de usuários")
    class ListarUsuariosTest {

        @Test
        @DisplayName("4.1 Deve retornar página de usuários com filtros e status 200")
        void deveRetornarListaDeUsuariosComSucesso() {
            Usuario usuario1 = criarUsuarioDomain(1L, "Ana Maria Souza", "ana.souza@lumina.com");
            Usuario usuario2 = criarUsuarioDomain(2L, "Carlos Silva", "carlos.silva@lumina.com");

            Pageable pageable = PageRequest.of(0, 6, Sort.by(Sort.Direction.ASC, "nome"));
            Page<Usuario> paginaUsuarios = new PageImpl<>(List.of(usuario1, usuario2), pageable, 2);

            Mockito.when(usuarioService.listarPaginado(2, null, "ana", true, pageable)).thenReturn(paginaUsuarios);

            ResponseEntity<Page<UsuarioResponse>> response = usuarioController.listarUsuarios(2, null, "ana", true, pageable);

            Assertions.assertEquals(200, response.getStatusCode().value());
            Assertions.assertNotNull(response.getBody());
            Assertions.assertEquals(2, response.getBody().getTotalElements());
            Mockito.verify(usuarioService).listarPaginado(2, null, "ana", true, pageable);
        }

        @Test
        @DisplayName("4.2 Deve retornar status 204 quando não houver usuários cadastrados")
        void deveRetornarStatus204QuandoListaVazia() {
            Pageable pageable = PageRequest.of(0, 6, Sort.by(Sort.Direction.ASC, "nome"));
            Mockito.when(usuarioService.listarPaginado(null, null, null, null, pageable))
                    .thenReturn(Page.empty(pageable));

            ResponseEntity<Page<UsuarioResponse>> response = usuarioController.listarUsuarios(null, null, null, null, pageable);

            Assertions.assertEquals(204, response.getStatusCode().value());
            Assertions.assertNull(response.getBody());
        }
    }

    @Nested
    @DisplayName("5. Teste de busca por ID")
    class BuscarPorIdTest {

        @Test
        @DisplayName("5.1 Deve retornar usuário encontrado com status 200")
        void deveRetornarUsuarioEncontradoComSucesso() {
            Usuario usuario = criarUsuarioDomain(1L, "Ana Maria Souza", "ana.souza@lumina.com");
            Mockito.when(usuarioService.buscarPorId(1L)).thenReturn(Optional.of(usuario));

            ResponseEntity<UsuarioResponse> response = usuarioController.buscarPorId(1L);

            Assertions.assertEquals(200, response.getStatusCode().value());
            Assertions.assertEquals("Ana Maria Souza", response.getBody().nome());
        }

        @Test
        @DisplayName("5.2 Deve retornar 404 quando usuário não existir")
        void deveLancarExcecaoQuandoUsuarioNaoEncontrado() {
            Mockito.when(usuarioService.buscarPorId(99L)).thenReturn(Optional.empty());
            ResponseEntity<UsuarioResponse> response = usuarioController.buscarPorId(99L);
            Assertions.assertEquals(404, response.getStatusCode().value());
        }
    }

    @Nested
    @DisplayName("6. Teste de desativação, reativação e reenvio de acesso")
    class GestaoStatusAcessoTest {

        @Test
        @DisplayName("6.1 Deve consultar prévia de desativação e desativar/reativar usuário")
        void deveDesativarEReativar() {
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken("recepcao@lumina.com", null));
            Mockito.when(usuarioService.obterPreviewDesativacao(2L))
                    .thenReturn(new DesativacaoPreviewResponse(2L, 3L));

            ResponseEntity<DesativacaoPreviewResponse> preview = usuarioController.obterPreviewDesativacao(2L);
            Assertions.assertEquals(200, preview.getStatusCode().value());
            Assertions.assertEquals(3L, preview.getBody().consultasFuturas());

            ResponseEntity<Void> desativacao = usuarioController.desativarUsuario(2L);
            Assertions.assertEquals(204, desativacao.getStatusCode().value());
            Mockito.verify(usuarioService).desativar(2L, "recepcao@lumina.com");

            ResponseEntity<Void> reativacao = usuarioController.reativarUsuario(2L);
            Assertions.assertEquals(204, reativacao.getStatusCode().value());
            Mockito.verify(usuarioService).reativar(2L);
        }

        @Test
        @DisplayName("6.2 Deve reenviar acesso e propagar exceção em DELETE legado se inexistente")
        void deveReenviarAcessoEManterCompatibilidadeDelete() {
            UsuarioAcessoResponse acesso = new UsuarioAcessoResponse(
                    2L, "Ana", "52998224725", "***.982.247-**", "ana@lumina.com",
                    2, "Dentista", "SP-1", true, true, true, null);
            Mockito.when(usuarioService.reenviarAcesso(2L)).thenReturn(acesso);

            ResponseEntity<UsuarioAcessoResponse> resp = usuarioController.reenviarAcesso(2L);
            Assertions.assertEquals(200, resp.getStatusCode().value());
            Assertions.assertTrue(resp.getBody().emailEnviado());

            Mockito.doThrow(new EntidadeNaoEncontradaException("Usuario de id: 99 não encontrado"))
                    .when(usuarioService).desativar(eq(99L), any());
            assertThrows(EntidadeNaoEncontradaException.class, () -> usuarioController.deletarUsuario(99L));
        }
    }

    @Nested
    @DisplayName("7. Teste de atualização de usuário")
    class AtualizarTest {

        @Test
        @DisplayName("7.1 Deve atualizar usuário com sucesso e retornar status 200")
        void deveAtualizarUsuarioComSucesso() {
            UsuarioAtualizacaoRequest request = UsuarioAtualizacaoRequest.builder()
                    .nome("Ana Maria Souza Atualizado")
                    .email("ana.souza.atualizado@lumina.com")
                    .build();

            Usuario usuarioAtualizado = criarUsuarioDomain(1L, "Ana Maria Souza Atualizado", "ana.souza.atualizado@lumina.com");
            Mockito.when(usuarioService.atualizar(any(UsuarioAtualizacaoRequest.class), anyLong()))
                    .thenReturn(usuarioAtualizado);

            ResponseEntity<UsuarioResponse> response = usuarioController.atualizar(request, 1L);

            Assertions.assertEquals(200, response.getStatusCode().value());
            Assertions.assertEquals("Ana Maria Souza Atualizado", response.getBody().nome());
        }

        @Test
        @DisplayName("7.2 Deve impedir dentista de atualizar outro usuário ou alterar o próprio perfil")
        void deveImpedirDentistaDeAtualizarOutroUsuario() {
            SecurityContextHolder.getContext().setAuthentication(
                    new UsernamePasswordAuthenticationToken(
                            "dentista@lumina.com",
                            null,
                            List.of(new SimpleGrantedAuthority("ROLE_DENTISTA"))));

            Usuario dentistaLogado = criarUsuarioDomain(5L, "Dr. Dentista", "dentista@lumina.com");
            Mockito.when(usuarioLogadoService.buscarPorEmail("dentista@lumina.com"))
                    .thenReturn(Optional.of(dentistaLogado));

            UsuarioAtualizacaoRequest reqOutro = UsuarioAtualizacaoRequest.builder().nome("Hack").build();
            assertThrows(AccessDeniedException.class, () -> usuarioController.atualizar(reqOutro, 8L));

            UsuarioAtualizacaoRequest reqPerfil = UsuarioAtualizacaoRequest.builder().fkPerfil(1).build();
            assertThrows(AccessDeniedException.class, () -> usuarioController.atualizar(reqPerfil, 5L));

            Mockito.verifyNoInteractions(usuarioService);
        }

        @Test
        @DisplayName("7.3 Deve lançar EntidadeNaoEncontradaException ao tentar atualizar usuário inexistente")
        void deveLancarExcecaoAoAtualizarUsuarioInexistente() {
            UsuarioAtualizacaoRequest request = UsuarioAtualizacaoRequest.builder().nome("Teste").build();
            Mockito.when(usuarioService.atualizar(any(UsuarioAtualizacaoRequest.class), anyLong()))
                    .thenThrow(new EntidadeNaoEncontradaException("Usuario de id: 99 não encontrado"));

            assertThrows(EntidadeNaoEncontradaException.class, () -> usuarioController.atualizar(request, 99L));
        }
    }
}
