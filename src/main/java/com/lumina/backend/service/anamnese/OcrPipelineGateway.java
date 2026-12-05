package com.lumina.backend.service.anamnese;

import com.lumina.backend.dto.anamnese.OcrRespostaDTO;

public interface OcrPipelineGateway {
    OcrRespostaDTO.FichaAnamneseWrapperDTO processarTextoOcr(String ocrText, String correlationId);
    OcrRespostaDTO.FichaAnamneseWrapperDTO processarFallbackImagem(byte[] bytes, String contentType, String correlationId);
}
