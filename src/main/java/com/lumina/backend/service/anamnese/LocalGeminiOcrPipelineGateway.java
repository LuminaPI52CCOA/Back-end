package com.lumina.backend.service.anamnese;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lumina.backend.dto.anamnese.OcrRespostaDTO;
import com.lumina.backend.exception.FormatoArquivoInvalidoException;
import com.lumina.backend.service.gemini.GeminiAIService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@ConditionalOnProperty(name = "lumina.ocr.mode", havingValue = "local")
public class LocalGeminiOcrPipelineGateway implements OcrPipelineGateway {

    private final GeminiAIService geminiAIService;
    private final ObjectMapper objectMapper;

    public LocalGeminiOcrPipelineGateway(GeminiAIService geminiAIService, ObjectMapper objectMapper) {
        this.geminiAIService = geminiAIService;
        this.objectMapper = objectMapper;
    }

    @Override
    public OcrRespostaDTO.FichaAnamneseWrapperDTO processarTextoOcr(String ocrText, String correlationId) {
        log.trace("OCR [{}]: Executando pipeline local Gemini (texto OCR)", correlationId);
        String retornoApi = geminiAIService.transformarEmJson(ocrText);
        return converterResposta(retornoApi);
    }

    @Override
    public OcrRespostaDTO.FichaAnamneseWrapperDTO processarFallbackImagem(
            byte[] bytes,
            String contentType,
            String correlationId
    ) {
        log.trace("OCR [{}]: Executando pipeline local Gemini Vision (imagem/PDF)", correlationId);
        String retornoApi = geminiAIService.transformarImagemEmJson(bytes, contentType);
        return converterResposta(retornoApi);
    }

    private OcrRespostaDTO.FichaAnamneseWrapperDTO converterResposta(String retornoApi) {
        JsonNode json = geminiAIService.limparJsonGemini(retornoApi);
        if (json == null || json.isNull() || json.isEmpty()) {
            throw new FormatoArquivoInvalidoException("Resposta do processamento de IA inválida ou vazia.");
        }

        try {
            OcrRespostaDTO.FichaAnamneseWrapperDTO ficha =
                    objectMapper.treeToValue(json, OcrRespostaDTO.FichaAnamneseWrapperDTO.class);
            if (ficha == null || ficha.fichaAnamnese() == null || ficha.fichaAnamnese().perguntas() == null) {
                throw new FormatoArquivoInvalidoException("Campos obrigatórios da ficha de anamnese não encontrados na resposta da IA.");
            }
            return ficha;
        } catch (FormatoArquivoInvalidoException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new FormatoArquivoInvalidoException("Estrutura do JSON retornado pela IA é inválida.");
        }
    }
}
