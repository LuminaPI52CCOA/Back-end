package com.lumina.backend.security;

import com.lumina.backend.dto.usuario.UsuarioDetalhesDto;
import com.lumina.backend.exception.SenhaProvisoriaExpiradaException;
import com.lumina.backend.service.usuario.AutenticacaoService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Testes unitários AutenticacaoProvider")
class AutenticacaoProviderTest {

    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    private static final Clock RELOGIO_FIXO = Clock.fixed(
            ZonedDateTime.of(2026, 11, 22, 12, 0, 0, 0, ZONA).toInstant(), ZONA);

    @Mock
    private AutenticacaoService autenticacaoService;

    @Mock
    private PasswordEncoder passwordEncoder;

    private AutenticacaoProvider provider;

    @BeforeEach
    void setUp() {
        provider = new AutenticacaoProvider(autenticacaoService, passwordEncoder, RELOGIO_FIXO);
    }

    @Test
    @DisplayName("Deve autenticar com sucesso quando a senha corresponder ao hash")
    void deveAutenticarComSucesso() {
        UserDetails userDetails = new User(
                "ana@lumina.com",
                "$2a$10$hash",
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN"))
        );

        when(autenticacaoService.loadUserByUsername("ana@lumina.com")).thenReturn(userDetails);
        when(passwordEncoder.matches("senha123", "$2a$10$hash")).thenReturn(true);

        Authentication authRequest = new UsernamePasswordAuthenticationToken("ana@lumina.com", "senha123");
        Authentication resultado = provider.authenticate(authRequest);

        assertNotNull(resultado);
        assertEquals(userDetails, resultado.getPrincipal());
        assertNull(resultado.getCredentials());
        assertEquals(1, resultado.getAuthorities().size());
    }

    @Test
    @DisplayName("Deve lançar BadCredentialsException quando a senha for inválida mesmo se conta estiver inativa")
    void deveLancarBadCredentialsAntesDeChecarStatus() {
        UsuarioDetalhesDto userDetails = new UsuarioDetalhesDto(
                1L, "Ana", "ana@lumina.com", "$2a$10$hash", 2, "Dentista", false, false, null);

        when(autenticacaoService.loadUserByUsername("ana@lumina.com")).thenReturn(userDetails);
        when(passwordEncoder.matches("senhaErrada", "$2a$10$hash")).thenReturn(false);

        Authentication authRequest = new UsernamePasswordAuthenticationToken("ana@lumina.com", "senhaErrada");

        assertThrows(BadCredentialsException.class, () -> provider.authenticate(authRequest));
    }

    @Test
    @DisplayName("Deve lançar DisabledException quando usuário estiver desativado e senha for válida")
    void deveRejeitarUsuarioDesativado() {
        UsuarioDetalhesDto userDetails = new UsuarioDetalhesDto(
                1L, "Ana", "ana@lumina.com", "$2a$10$hash", 2, "Dentista", false, false, null);

        when(autenticacaoService.loadUserByUsername("ana@lumina.com")).thenReturn(userDetails);
        when(passwordEncoder.matches("senha123", "$2a$10$hash")).thenReturn(true);

        Authentication authRequest = new UsernamePasswordAuthenticationToken("ana@lumina.com", "senha123");

        assertThrows(DisabledException.class, () -> provider.authenticate(authRequest));
    }

    @Test
    @DisplayName("Deve lançar SenhaProvisoriaExpiradaException quando senha provisória estiver expirada")
    void deveRejeitarSenhaProvisoriaExpirada() {
        LocalDateTime expirada = LocalDateTime.of(2026, 11, 22, 11, 59);
        UsuarioDetalhesDto userDetails = new UsuarioDetalhesDto(
                1L, "Ana", "ana@lumina.com", "$2a$10$hash", 2, "Dentista", true, true, expirada);

        when(autenticacaoService.loadUserByUsername("ana@lumina.com")).thenReturn(userDetails);
        when(passwordEncoder.matches("tmp123", "$2a$10$hash")).thenReturn(true);

        Authentication authRequest = new UsernamePasswordAuthenticationToken("ana@lumina.com", "tmp123");

        SenhaProvisoriaExpiradaException ex = assertThrows(
                SenhaProvisoriaExpiradaException.class, () -> provider.authenticate(authRequest));
        assertTrue(ex.getMessage().contains("expirou"));
    }

    @Test
    @DisplayName("Deve autenticar usuário com senha provisória dentro da validade")
    void deveAutenticarComSenhaProvisoriaValida() {
        LocalDateTime validaAte = LocalDateTime.of(2026, 11, 25, 12, 0);
        UsuarioDetalhesDto userDetails = new UsuarioDetalhesDto(
                1L, "Ana", "ana@lumina.com", "$2a$10$hash", 2, "Dentista", true, true, validaAte);

        when(autenticacaoService.loadUserByUsername("ana@lumina.com")).thenReturn(userDetails);
        when(passwordEncoder.matches("tmp123", "$2a$10$hash")).thenReturn(true);

        Authentication authRequest = new UsernamePasswordAuthenticationToken("ana@lumina.com", "tmp123");
        Authentication resultado = provider.authenticate(authRequest);

        assertNotNull(resultado);
        assertEquals(userDetails, resultado.getPrincipal());
    }

    @Test
    @DisplayName("Deve suportar UsernamePasswordAuthenticationToken")
    void deveSuportarUsernamePasswordAuthenticationToken() {
        assertTrue(provider.supports(UsernamePasswordAuthenticationToken.class));
        assertFalse(provider.supports(Authentication.class));
    }
}
