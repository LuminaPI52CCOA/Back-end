package com.lumina.backend.dto.usuario;

import com.lumina.backend.model.Usuario;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public record UsuarioDetalhesDto(
        Long idUsuario,
        String nome,
        String email,
        String senha,
        Integer fkPerfil,
        String perfilNome,
        Boolean ativo,
        Boolean primeiroAcesso,
        LocalDateTime senhaTemporariaExpiraEm
) implements UserDetails {

    public UsuarioDetalhesDto(Usuario usuario) {
        this(
                usuario.getIdUsuario(),
                usuario.getNome(),
                usuario.getEmail(),
                usuario.getSenha(),
                usuario.getPerfil() != null ? usuario.getPerfil().getIdPerfil() : null,
                usuario.getPerfil() != null ? usuario.getPerfil().getNome() : null,
                usuario.getAtivo(),
                usuario.getPrimeiroAcesso(),
                usuario.getSenhaTemporariaExpiraEm()
        );
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        if (this.fkPerfil != null) {
            String roleName = switch (this.fkPerfil) {
                case 1 -> "ROLE_ADMIN";
                case 2 -> "ROLE_DENTISTA";
                case 3 -> "ROLE_RECEPCIONISTA";
                default -> resolverPorNomePerfil();
            };
            return List.of(new SimpleGrantedAuthority(roleName));
        }
        if (this.perfilNome != null && !this.perfilNome.isBlank()) {
            return List.of(new SimpleGrantedAuthority(resolverPorNomePerfil()));
        }
        return Collections.emptyList();
    }

    private String resolverPorNomePerfil() {
        if (this.perfilNome != null && !this.perfilNome.isBlank()) {
            return "ROLE_" + this.perfilNome.trim().toUpperCase(Locale.ROOT);
        }
        return "ROLE_USER";
    }

    @Override
    public String getPassword() {
        return senha;
    }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return Boolean.TRUE.equals(this.ativo);
    }

    public boolean isPrimeiroAcesso() {
        return Boolean.TRUE.equals(this.primeiroAcesso);
    }

    public boolean isSenhaTemporariaExpirada(LocalDateTime agora) {
        return isPrimeiroAcesso()
                && this.senhaTemporariaExpiraEm != null
                && agora != null
                && !agora.isBefore(this.senhaTemporariaExpiraEm);
    }
}
