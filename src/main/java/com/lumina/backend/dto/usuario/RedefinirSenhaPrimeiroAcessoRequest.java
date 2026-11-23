package com.lumina.backend.dto.usuario;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

@Schema(description = "Dados para redefinicao obrigatoria de senha no primeiro acesso")
public record RedefinirSenhaPrimeiroAcessoRequest(
        @NotBlank(message = "Senha provisória atual é obrigatória.")
        @Schema(description = "Senha provisoria recebida por e-mail", example = "Tmp@123456")
        String senhaAtual,

        @NotBlank(message = "Nova senha é obrigatória.")
        @Schema(description = "Nova senha definitiva conforme politica de seguranca", example = "NovaSenha@2026")
        String novaSenha,

        @NotBlank(message = "Confirmação de senha é obrigatória.")
        @Schema(description = "Confirmacao da nova senha definitiva", example = "NovaSenha@2026")
        String confirmacaoSenha
) {
}
