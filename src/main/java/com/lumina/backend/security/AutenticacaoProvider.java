package com.lumina.backend.security;

import com.lumina.backend.dto.usuario.UsuarioDetalhesDto;
import com.lumina.backend.exception.SenhaProvisoriaExpiradaException;
import com.lumina.backend.service.usuario.AutenticacaoService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Locale;

public class AutenticacaoProvider implements AuthenticationProvider {

    private final AutenticacaoService usuarioAutorizacaoService;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public AutenticacaoProvider(AutenticacaoService usuarioAutorizacaoService, PasswordEncoder passwordEncoder) {
        this(usuarioAutorizacaoService, passwordEncoder, Clock.systemDefaultZone());
    }

    @Autowired
    public AutenticacaoProvider(AutenticacaoService usuarioAutorizacaoService,
                                PasswordEncoder passwordEncoder,
                                Clock clock) {
        this.usuarioAutorizacaoService = usuarioAutorizacaoService;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock != null ? clock : Clock.systemDefaultZone();
    }

    @Override
    public Authentication authenticate(final Authentication authentication) throws AuthenticationException {
        final String username = authentication.getName() != null
                ? authentication.getName().trim().toLowerCase(Locale.ROOT)
                : "";
        final String password = authentication.getCredentials() != null
                ? authentication.getCredentials().toString()
                : "";

        UserDetails userDetails = this.usuarioAutorizacaoService.loadUserByUsername(username);

        // Valida a senha primeiro para nao revelar se a conta esta desativada ou expirada sem credencial valida
        if (!this.passwordEncoder.matches(password, userDetails.getPassword())) {
            throw new BadCredentialsException("Usuário ou Senha inválidos");
        }

        if (!userDetails.isEnabled()) {
            throw new DisabledException("Usuário desativado. Procure a recepção.");
        }

        if (userDetails instanceof UsuarioDetalhesDto detalhes
                && detalhes.isSenhaTemporariaExpirada(LocalDateTime.now(clock))) {
            throw new SenhaProvisoriaExpiradaException(
                    "Sua senha provisória expirou. Solicite um novo acesso à recepção.");
        }

        return new UsernamePasswordAuthenticationToken(userDetails, null, userDetails.getAuthorities());
    }

    @Override
    public boolean supports(final Class<?> authentication) {
        return authentication.equals(UsernamePasswordAuthenticationToken.class);
    }
}
