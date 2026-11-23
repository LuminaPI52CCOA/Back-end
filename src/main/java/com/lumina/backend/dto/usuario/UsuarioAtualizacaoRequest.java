package com.lumina.backend.dto.usuario;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import lombok.Builder;
import org.hibernate.validator.constraints.br.CPF;

@Builder
@Schema(description = "Dados de entrada para atualizacao cadastral de usuario (sem alteracao de senha ou status)")
public record UsuarioAtualizacaoRequest(
        @Schema(description = "Nome completo do usuario", example = "Ana Maria Souza")
        String nome,

        @CPF(message = "CPF inválido.")
        @Schema(description = "CPF do usuario", example = "12345678901")
        String cpf,

        @Email(message = "E-mail inválido.")
        @Schema(description = "Email valido para acesso do usuario", example = "ana.souza@lumina.com", format = "email")
        String email,

        @Schema(description = "Identificador do perfil vinculado ao usuario", example = "2")
        Integer fkPerfil,

        @Schema(description = "Codigo CRO do profissional (obrigatorio para Dentista)", example = "SP-CD-12345")
        String cro
) {
}
