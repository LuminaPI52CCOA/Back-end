package com.lumina.backend.dto.usuario;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Previa de impacto antes da desativacao de um usuario")
public record DesativacaoPreviewResponse(
        @Schema(description = "Identificador do usuario analisado", example = "2")
        Long idUsuario,
        @Schema(description = "Quantidade de consultas futuras ativas vinculadas ao dentista", example = "3")
        long consultasFuturas
) {
}
