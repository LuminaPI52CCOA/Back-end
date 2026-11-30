package com.lumina.backend.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lumina.backend.dto.usuario.UsuarioDetalhesDto;
import jakarta.servlet.FilterChain;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@DisplayName("Testes unitários PrimeiroAcessoFilter")
class PrimeiroAcessoFilterTest {

    private PrimeiroAcessoFilter filter;
    private FilterChain filterChain;

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();
        filter = new PrimeiroAcessoFilter(objectMapper);
        filterChain = mock(FilterChain.class);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    private void autenticar(boolean primeiroAcesso) {
        UsuarioDetalhesDto detalhes = new UsuarioDetalhesDto(
                10L, "Ana", "ana@lumina.com", "hash", 2, "Dentista", true, primeiroAcesso, null);
        SecurityContextHolder.getContext().setAuthentication(
                new UsernamePasswordAuthenticationToken(detalhes, null, detalhes.getAuthorities()));
    }

    @Test
    @DisplayName("Deve bloquear endpoints protegidos com 403 quando primeiroAcesso for true")
    void deveBloquearEndpointsQuandoPrimeiroAcessoPendente() throws Exception {
        autenticar(true);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/clientes");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, filterChain);

        assertEquals(403, response.getStatus());
        assertTrue(response.getContentAsString().contains("PRIMEIRO_ACESSO_PENDENTE"));
        assertTrue(response.getContentAsString().contains("Troca de senha obrigatória"));
        verifyNoInteractions(filterChain);
    }

    @Test
    @DisplayName("Deve permitir redefinir senha e logout mesmo quando primeiroAcesso for true")
    void devePermitirRotasDePrimeiroAcessoELogout() throws Exception {
        autenticar(true);

        MockHttpServletRequest reqTroca = new MockHttpServletRequest("POST", "/usuarios/primeiro-acesso/senha");
        MockHttpServletResponse resTroca = new MockHttpServletResponse();
        filter.doFilter(reqTroca, resTroca, filterChain);

        MockHttpServletRequest reqLogout = new MockHttpServletRequest("POST", "/usuarios/logout");
        MockHttpServletResponse resLogout = new MockHttpServletResponse();
        filter.doFilter(reqLogout, resLogout, filterChain);

        MockHttpServletRequest reqHealth = new MockHttpServletRequest("GET", "/actuator/health");
        MockHttpServletResponse resHealth = new MockHttpServletResponse();
        filter.doFilter(reqHealth, resHealth, filterChain);

        verify(filterChain, times(1)).doFilter(reqTroca, resTroca);
        verify(filterChain, times(1)).doFilter(reqLogout, resLogout);
        verify(filterChain, times(1)).doFilter(reqHealth, resHealth);
    }

    @Test
    @DisplayName("Deve liberar acesso normalmente quando primeiroAcesso for false")
    void deveLiberarQuandoPrimeiroAcessoConcluido() throws Exception {
        autenticar(false);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/clientes");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, filterChain);

        assertEquals(200, response.getStatus());
        verify(filterChain).doFilter(request, response);
    }
}
