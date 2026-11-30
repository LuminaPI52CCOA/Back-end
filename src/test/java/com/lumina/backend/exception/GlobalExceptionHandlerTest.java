package com.lumina.backend.exception;

import com.lumina.backend.exception.dto.ErroRespostaDto;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GlobalExceptionHandlerTest {

    @Mock
    private HttpServletRequest request;

    @InjectMocks
    private GlobalExceptionHandler handler;

    @Test
    @DisplayName("Deve tratar EntidadeNaoEncontradaException com status 404")
    void deveTratarEntidadeNaoEncontrada() {
        when(request.getRequestURI()).thenReturn("/clientes/99");

        ResponseEntity<ErroRespostaDto> resposta = handler.handleEntidadeNaoEncontrada(
                new EntidadeNaoEncontradaException("Cliente não encontrado!"),
                request
        );

        assertEquals(HttpStatus.NOT_FOUND, resposta.getStatusCode());
        assertNotNull(resposta.getBody());
        assertEquals(404, resposta.getBody().status());
        assertEquals("Cliente não encontrado!", resposta.getBody().mensagem());
        assertEquals("/clientes/99", resposta.getBody().caminho());
    }

    @Test
    @DisplayName("Deve tratar CpfDuplicadoException com status 409")
    void deveTratarCpfDuplicado() {
        when(request.getRequestURI()).thenReturn("/clientes");

        ResponseEntity<ErroRespostaDto> resposta = handler.handleConflito(
                new CpfDuplicadoException("CPF já existe"),
                request
        );

        assertEquals(HttpStatus.CONFLICT, resposta.getStatusCode());
        assertNotNull(resposta.getBody());
        assertEquals(409, resposta.getBody().status());
        assertEquals("CPF já existe", resposta.getBody().mensagem());
    }

    @Test
    @DisplayName("Deve tratar RegraNegocioException com status 400")
    void deveTratarRegraNegocio() {
        when(request.getRequestURI()).thenReturn("/usuarios");

        ResponseEntity<ErroRespostaDto> resposta = handler.handleRegraNegocio(
                new RegraNegocioException("CRO é obrigatório para dentistas"),
                request
        );

        assertEquals(HttpStatus.BAD_REQUEST, resposta.getStatusCode());
        assertNotNull(resposta.getBody());
        assertEquals(400, resposta.getBody().status());
        assertEquals("CRO é obrigatório para dentistas", resposta.getBody().mensagem());
    }

    @Test
    @DisplayName("Deve tratar DisabledException e SenhaProvisoriaExpiradaException com status 403 e código específico")
    void deveTratarUsuarioDesativadoESenhaExpirada() {
        when(request.getRequestURI()).thenReturn("/usuarios/login");

        ResponseEntity<ErroRespostaDto> desativado = handler.handleDisabledUser(
                new DisabledException("Usuário desativado. Procure a recepção."),
                request
        );
        assertEquals(HttpStatus.FORBIDDEN, desativado.getStatusCode());
        assertEquals("USUARIO_DESATIVADO", desativado.getBody().codigo());

        ResponseEntity<ErroRespostaDto> expirada = handler.handleSenhaProvisoriaExpirada(
                new SenhaProvisoriaExpiradaException("Sua senha provisória expirou."),
                request
        );
        assertEquals(HttpStatus.FORBIDDEN, expirada.getStatusCode());
        assertEquals("SENHA_PROVISORIA_EXPIRADA", expirada.getBody().codigo());
    }

    @Test
    @DisplayName("Deve tratar BadCredentialsException com status 401")
    void deveTratarBadCredentials() {
        when(request.getRequestURI()).thenReturn("/usuarios/login");

        ResponseEntity<ErroRespostaDto> resposta = handler.handleBadCredentials(
                new BadCredentialsException("Credenciais inválidas"),
                request
        );

        assertEquals(HttpStatus.UNAUTHORIZED, resposta.getStatusCode());
        assertEquals(401, resposta.getBody().status());
    }

    @Test
    @DisplayName("Deve tratar AccessDeniedException com status 403")
    void deveTratarAccessDenied() {
        when(request.getRequestURI()).thenReturn("/usuarios");

        ResponseEntity<ErroRespostaDto> resposta = handler.handleAccessDenied(
                new AccessDeniedException("Acesso negado"),
                request
        );

        assertEquals(HttpStatus.FORBIDDEN, resposta.getStatusCode());
        assertNotNull(resposta.getBody());
        assertEquals(403, resposta.getBody().status());
    }

    @Test
    @DisplayName("Deve tratar Exception generica com status 500 sem expor stacktrace")
    void deveTratarExceptionGenerica() {
        when(request.getRequestURI()).thenReturn("/test");

        ResponseEntity<ErroRespostaDto> resposta = handler.handleGenericException(
                new NullPointerException("Internal null reference"),
                request
        );

        assertEquals(HttpStatus.INTERNAL_SERVER_ERROR, resposta.getStatusCode());
        assertNotNull(resposta.getBody());
        assertEquals(500, resposta.getBody().status());
        assertEquals("Ocorreu um erro interno no servidor. Por favor, tente novamente mais tarde.", resposta.getBody().mensagem());
    }
}
