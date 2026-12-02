package com.lumina.backend.model;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

@Entity
@Table(name = "usuario")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Usuario implements UserDetails {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long idUsuario;
    private String nome;

    @Column(unique = true)
    private String cpf;

    @Column(unique = true)
    private String email;

    private String senha;

    @ManyToOne
    @JoinColumn(name = "fk_perfil")
    private Perfil perfil;

    private String cro;
    private Boolean ativo;

    @Column(name = "primeiro_acesso", nullable = false)
    private Boolean primeiroAcesso = false;

    @Column(name = "senha_temporaria_expira_em")
    private LocalDateTime senhaTemporariaExpiraEm;

    @Column(name = "data_desativacao")
    private LocalDateTime dataDesativacao;

    public Usuario(Long idUsuario, String nome, String cpf, String email, String senha,
                   Perfil perfil, String cro, Boolean ativo) {
        this(idUsuario, nome, cpf, email, senha, perfil, cro, ativo, false, null, null);
    }

    @PrePersist
    public void prePersist() {
        if (this.ativo == null) {
            this.ativo = true;
        }
        if (this.primeiroAcesso == null) {
            this.primeiroAcesso = false;
        }
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + (this.perfil != null && this.perfil.getNome() != null ? this.perfil.getNome().toUpperCase() : "USER")));
    }

    @Override
    public String getPassword() {
        return this.senha;
    }

    @Override
    public String getUsername() {
        return this.email;
    }

    @Override
    public boolean isEnabled() {
        return estaAtivo();
    }

    public boolean estaAtivo() {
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
