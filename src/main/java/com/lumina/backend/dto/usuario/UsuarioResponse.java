package com.lumina.backend.dto.usuario;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;

@Schema(description = "Dados de resposta de usuario (sem exposicao de senha)")
public record UsuarioResponse(
        @Schema(description = "Identificador unico do usuario", example = "1", type = "integer", format = "int64")
        Long idUsuario,
        @Schema(description = "Nome completo do usuario", example = "Ana Maria Souza", type = "string")
        String nome,
        @Schema(description = "CPF do usuario contendo apenas numeros", example = "12345678901", type = "string")
        String cpf,
        @Schema(description = "CPF ofuscado para exibicao em listagens", example = "***.456.789-**", type = "string")
        String cpfMascarado,
        @Schema(description = "Email de contato do usuario", example = "ana.souza@lumina.com", type = "string", format = "email")
        String email,
        @Schema(description = "Identificador do perfil vinculado ao usuario", example = "2", type = "integer", format = "int32")
        Integer fkPerfil,
        @Schema(description = "Nome do perfil vinculado ao usuario", example = "Dentista", type = "string")
        String perfil,
        @Schema(description = "Codigo CRO do profissional", example = "SP-CD-12345", type = "string")
        String cro,
        @Schema(description = "Indica se o usuario esta ativo no sistema", example = "true", type = "boolean")
        Boolean ativo,
        @Schema(description = "Indica se o usuario ainda precisa trocar a senha provisoria no primeiro acesso", example = "false", type = "boolean")
        Boolean primeiroAcesso,
        @Schema(description = "Data e hora da desativacao logica, quando aplicavel", example = "2026-11-22T15:30:00")
        LocalDateTime dataDesativacao
) {
}
