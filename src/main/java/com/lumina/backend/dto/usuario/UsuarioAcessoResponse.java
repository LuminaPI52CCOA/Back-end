package com.lumina.backend.dto.usuario;

import com.fasterxml.jackson.annotation.JsonInclude;
import io.swagger.v3.oas.annotations.media.Schema;

@JsonInclude(JsonInclude.Include.NON_NULL)
@Schema(description = "Dados de resposta de usuario com resultado do envio de acesso provisorio por e-mail")
public record UsuarioAcessoResponse(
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
        @Schema(description = "Indica se o usuario esta com primeiro acesso pendente", example = "true", type = "boolean")
        Boolean primeiroAcesso,
        @Schema(description = "Indica se o e-mail com a senha provisoria foi enviado com sucesso", example = "true", type = "boolean")
        Boolean emailEnviado,
        @Schema(description = "Aviso amigavel quando o e-mail nao puder ser enviado", example = "Usuário cadastrado, mas não foi possível enviar o e-mail")
        String avisoEmail
) {
}
