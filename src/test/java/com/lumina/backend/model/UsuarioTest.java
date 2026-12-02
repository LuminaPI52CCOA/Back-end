package com.lumina.backend.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Testes unitários da entidade Usuario")
class UsuarioTest {

    @Test
    @DisplayName("Deve identificar usuário ativo apenas quando flag ativo for true")
    void deveValidarStatusAtivo() {
        Usuario ativo = new Usuario();
        ativo.setAtivo(true);

        Usuario inativo = new Usuario();
        inativo.setAtivo(false);

        Usuario nulo = new Usuario();

        assertTrue(ativo.estaAtivo());
        assertTrue(ativo.isEnabled());
        assertFalse(inativo.estaAtivo());
        assertFalse(inativo.isEnabled());
        assertFalse(nulo.estaAtivo());
        assertFalse(nulo.isEnabled());
    }

    @Test
    @DisplayName("Deve validar expiração de senha provisória e valores padrão no prePersist")
    void deveValidarPrimeiroAcessoEExpiracao() {
        LocalDateTime agora = LocalDateTime.of(2026, 11, 22, 12, 0);
        Usuario usuario = new Usuario();
        usuario.setAtivo(null);
        usuario.setPrimeiroAcesso(null);
        usuario.prePersist();

        assertTrue(usuario.getAtivo());
        assertFalse(usuario.isPrimeiroAcesso());
        assertFalse(usuario.isSenhaTemporariaExpirada(agora));

        usuario.setPrimeiroAcesso(true);
        usuario.setSenhaTemporariaExpiraEm(agora.plusHours(1));
        assertFalse(usuario.isSenhaTemporariaExpirada(agora));

        usuario.setSenhaTemporariaExpiraEm(agora);
        assertTrue(usuario.isSenhaTemporariaExpirada(agora));

        usuario.setSenhaTemporariaExpiraEm(agora.minusMinutes(1));
        assertTrue(usuario.isSenhaTemporariaExpirada(agora));
    }
}
