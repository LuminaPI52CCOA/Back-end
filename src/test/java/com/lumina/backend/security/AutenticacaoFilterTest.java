package com.lumina.backend.security;

import com.lumina.backend.controller.UsuarioController;
import com.lumina.backend.dto.usuario.UsuarioDetalhesDto;
import com.lumina.backend.service.usuario.AutenticacaoService;
import io.jsonwebtoken.MalformedJwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Testes unitários AutenticacaoFilter")
class AutenticacaoFilterTest {

    @Mock
    private AutenticacaoService autenticacaoService;

    @Mock
    private GerenciadorTokenJwt jwtTokenManager;

    @Mock
    private FilterChain filterChain;

    @InjectMocks
    private AutenticacaoFilter filter;

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("Deve autenticar usuário via cabeçalho Authorization Bearer")
    void deveAutenticarViaAuthorizationHeader() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/clientes");
        request.addHeader("Authorization", "Bearer token-valido");
        MockHttpServletResponse response = new MockHttpServletResponse();

        UserDetails userDetails = new User("ana@lumina.com", "x", Collections.emptyList());

        when(jwtTokenManager.getUsernameFromToken("token-valido")).thenReturn("ana@lumina.com");
        when(autenticacaoService.loadUserByUsername("ana@lumina.com")).thenReturn(userDetails);
        when(jwtTokenManager.validateToken("token-valido", userDetails)).thenReturn(true);

        filter.doFilter(request, response, filterChain);

        assertNotNull(SecurityContextHolder.getContext().getAuthentication());
        assertEquals("ana@lumina.com", SecurityContextHolder.getContext().getAuthentication().getName());
        verify(filterChain).doFilter(request, response);
    }

    @Test
    @DisplayName("Deve autenticar usuário via cookie HttpOnly")
    void deveAutenticarViaCookie() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/clientes");
        request.setCookies(new Cookie(UsuarioController.COOKIE_NOME, "token-cookie"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        UserDetails userDetails = new User("dentista@lumina.com", "x", Collections.emptyList());

        when(jwtTokenManager.getUsernameFromToken("token-cookie")).thenReturn("dentista@lumina.com");
        when(autenticacaoService.loadUserByUsername("dentista@lumina.com")).thenReturn(userDetails);
        when(jwtTokenManager.validateToken("token-cookie", userDetails)).thenReturn(true);

        filter.doFilter(request, response, filterChain);

        assertNotNull(SecurityContextHolder.getContext().getAuthentication());
        assertEquals("dentista@lumina.com", SecurityContextHolder.getContext().getAuthentication().getName());
        verify(filterChain).doFilter(request, response);
    }

    @Test
    @DisplayName("Deve invalidar sessão e limpar cookie quando usuário estiver desativado")
    void deveInvalidarSessaoQuandoUsuarioDesativado() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/clientes");
        request.setCookies(new Cookie(UsuarioController.COOKIE_NOME, "token-cookie"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        UserDetails userDesativado = new UsuarioDetalhesDto(
                5L, "Ana", "ana@lumina.com", "hash", 2, "Dentista", false, false, null);

        when(jwtTokenManager.getUsernameFromToken("token-cookie")).thenReturn("ana@lumina.com");
        when(autenticacaoService.loadUserByUsername("ana@lumina.com")).thenReturn(userDesativado);

        filter.doFilter(request, response, filterChain);

        assertNull(SecurityContextHolder.getContext().getAuthentication());
        String setCookie = response.getHeader(HttpHeaders.SET_COOKIE);
        assertNotNull(setCookie);
        assertTrue(setCookie.contains("Max-Age=0"));
        verify(jwtTokenManager, never()).validateToken(any(), any());
        verify(filterChain).doFilter(request, response);
    }

    @Test
    @DisplayName("Deve ignorar token de usuário inexistente e limpar cookie")
    void deveIgnorarUsuarioNaoEncontrado() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/clientes");
        request.setCookies(new Cookie(UsuarioController.COOKIE_NOME, "token-fantasma"));
        MockHttpServletResponse response = new MockHttpServletResponse();

        when(jwtTokenManager.getUsernameFromToken("token-fantasma")).thenReturn("ghost@lumina.com");
        when(autenticacaoService.loadUserByUsername("ghost@lumina.com"))
                .thenThrow(new UsernameNotFoundException("nao encontrado"));

        filter.doFilter(request, response, filterChain);

        assertNull(SecurityContextHolder.getContext().getAuthentication());
        assertNotNull(response.getHeader(HttpHeaders.SET_COOKIE));
        verify(filterChain).doFilter(request, response);
    }

    @Test
    @DisplayName("Deve ignorar token malformado e prosseguir na cadeia de filtros sem autenticar")
    void deveIgnorarTokenMalformado() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/clientes");
        request.addHeader("Authorization", "Bearer token-invalido");
        MockHttpServletResponse response = new MockHttpServletResponse();

        when(jwtTokenManager.getUsernameFromToken("token-invalido"))
                .thenThrow(new MalformedJwtException("Formato inválido"));

        filter.doFilter(request, response, filterChain);

        assertNull(SecurityContextHolder.getContext().getAuthentication());
        verify(filterChain).doFilter(request, response);
    }
}
