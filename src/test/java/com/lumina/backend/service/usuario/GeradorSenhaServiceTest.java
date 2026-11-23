package com.lumina.backend.service.usuario;

import com.lumina.backend.exception.RegraNegocioException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Testes unitários GeradorSenhaService")
class GeradorSenhaServiceTest {

    private final GeradorSenhaService service = new GeradorSenhaService();

    @Test
    @DisplayName("Deve gerar senha provisória com mínimo de 10 caracteres e os 4 tipos exigidos")
    void deveGerarSenhaProvisoriaValida() {
        String senha = service.gerarSenhaProvisoria();

        assertNotNull(senha);
        assertTrue(senha.length() >= 10);
        assertTrue(senha.chars().anyMatch(Character::isUpperCase), "Deve conter maiúscula");
        assertTrue(senha.chars().anyMatch(Character::isLowerCase), "Deve conter minúscula");
        assertTrue(senha.chars().anyMatch(Character::isDigit), "Deve conter dígito");
        assertTrue(senha.chars().anyMatch(c -> !Character.isLetterOrDigit(c) && !Character.isWhitespace(c)),
                "Deve conter caractere especial");
        assertDoesNotThrow(() -> service.validarPoliticaSenha(senha));
    }

    @Test
    @DisplayName("Deve gerar senhas distintas a cada execução")
    void deveGerarSenhasAleatorias() {
        Set<String> geradas = new HashSet<>();
        for (int i = 0; i < 30; i++) {
            geradas.add(service.gerarSenhaProvisoria());
        }
        assertEquals(30, geradas.size());
    }

    @Test
    @DisplayName("Deve aceitar senha definitiva que atenda à política da RN12")
    void deveAceitarSenhaForte() {
        assertDoesNotThrow(() -> service.validarPoliticaSenha("Clinica@2026"));
    }

    @Test
    @DisplayName("Deve rejeitar senhas que violem a política de segurança")
    void deveRejeitarSenhasFracas() {
        assertThrows(RegraNegocioException.class, () -> service.validarPoliticaSenha(null));
        assertThrows(RegraNegocioException.class, () -> service.validarPoliticaSenha("Ab1@xyz"));
        assertThrows(RegraNegocioException.class, () -> service.validarPoliticaSenha("clinica@2026"));
        assertThrows(RegraNegocioException.class, () -> service.validarPoliticaSenha("CLINICA@2026"));
        assertThrows(RegraNegocioException.class, () -> service.validarPoliticaSenha("Clinica@abcd"));
        assertThrows(RegraNegocioException.class, () -> service.validarPoliticaSenha("Clinica2026"));
        assertThrows(RegraNegocioException.class, () -> service.validarPoliticaSenha("Clinica @2026"));
    }
}
