package com.lumina.backend.dto.usuario;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Builder;
import org.hibernate.validator.constraints.br.CPF;

@Builder
@Schema(description = "Dados de entrada para cadastro de usuario pelo recepcionista (sem senha)")
public record UsuarioCadastroRequest(
        @NotBlank(message = "Nome é obrigatório.")
        @Schema(description = "Nome completo do usuario", example = "Ana Maria Souza")
        String nome,

        @NotBlank(message = "CPF é obrigatório.")
        @CPF(message = "CPF inválido.")
        @Schema(description = "CPF do usuario contendo apenas numeros ou formatado", example = "12345678901")
        String cpf,

        @NotBlank(message = "E-mail é obrigatório.")
        @Email(message = "E-mail inválido.")
        @Schema(description = "Email valido para acesso do usuario", example = "ana.souza@lumina.com", format = "email")
        String email,

        @NotNull(message = "Perfil é obrigatório.")
        @Schema(description = "Identificador do perfil vinculado ao usuario (2=Dentista, 3=Recepcionista)", example = "2")
        Integer fkPerfil,

        @Schema(description = "Codigo CRO do profissional (obrigatorio apenas para perfil Dentista)", example = "SP-CD-12345")
        String cro
) {
}
