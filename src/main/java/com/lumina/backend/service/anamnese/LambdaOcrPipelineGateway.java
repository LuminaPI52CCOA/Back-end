package com.lumina.backend.service.anamnese;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lumina.backend.dto.anamnese.OcrRespostaDTO;
import com.lumina.backend.exception.FormatoArquivoInvalidoException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.lambda.LambdaClient;
import software.amazon.awssdk.services.lambda.model.InvocationType;
import software.amazon.awssdk.services.lambda.model.InvokeRequest;
import software.amazon.awssdk.services.lambda.model.InvokeResponse;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

@Slf4j
@Service
@ConditionalOnProperty(name = "lumina.ocr.mode", havingValue = "lambda", matchIfMissing = true)
public class LambdaOcrPipelineGateway implements OcrPipelineGateway {

    private static final String OCR_TEMP_PREFIX = "ocr-temp/";

    private final LambdaClient lambdaClient;
    private final S3Client s3Client;
    private final ObjectMapper objectMapper;
    private final String lambdaCorrigirName;
    private final String bucketName;

    public LambdaOcrPipelineGateway(
            LambdaClient lambdaClient,
            S3Client s3Client,
            ObjectMapper objectMapper,
            @Value("${aws.lambda.ocr-corrigir-name:lumina-ocr-corrigir-transcricao-dev}") String lambdaCorrigirName,
            @Value("${aws.s3.bucket-name:lumina-storage}") String bucketName
    ) {
        this.lambdaClient = lambdaClient;
        this.s3Client = s3Client;
        this.objectMapper = objectMapper;
        this.lambdaCorrigirName = lambdaCorrigirName;
        this.bucketName = bucketName;
    }

    @Override
    public OcrRespostaDTO.FichaAnamneseWrapperDTO processarTextoOcr(String ocrText, String correlationId) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("correlationId", correlationId);
        payload.put("mode", "TEXTRACT_TEXT");
        payload.put("ocrText", ocrText);

        return invocarLambdaOcr(payload, correlationId, "TEXTRACT_TEXT");
    }

    @Override
    public OcrRespostaDTO.FichaAnamneseWrapperDTO processarFallbackImagem(
            byte[] bytes,
            String contentType,
            String correlationId
    ) {
        String normalizedContentType = (contentType != null && !contentType.isBlank())
                ? contentType.trim().toLowerCase(Locale.ROOT)
                : "image/png";
        String ext = resolverExtensao(normalizedContentType);
        String key = OCR_TEMP_PREFIX + correlationId + ext;

        try {
            s3Client.putObject(
                    PutObjectRequest.builder()
                            .bucket(bucketName)
                            .key(key)
                            .contentType(normalizedContentType)
                            .build(),
                    RequestBody.fromBytes(bytes)
            );
        } catch (SdkException ex) {
            log.error("OCR [{}]: Falha ao enviar arquivo temporário ao S3 ({}): {}", correlationId, key, ex.getMessage());
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Não foi possível encaminhar a ficha para processamento de IA. Tente novamente em instantes."
            );
        }

        try {
            Map<String, Object> s3Payload = new LinkedHashMap<>();
            s3Payload.put("bucket", bucketName);
            s3Payload.put("key", key);
            s3Payload.put("contentType", normalizedContentType);

            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("correlationId", correlationId);
            payload.put("mode", "S3_IMAGE_FALLBACK");
            payload.put("s3", s3Payload);

            return invocarLambdaOcr(payload, correlationId, "S3_IMAGE_FALLBACK");
        } finally {
            removerObjetoTemporarioSeguro(key, correlationId);
        }
    }

    private OcrRespostaDTO.FichaAnamneseWrapperDTO invocarLambdaOcr(
            Map<String, Object> payload,
            String correlationId,
            String modo
    ) {
        String payloadJson;
        try {
            payloadJson = objectMapper.writeValueAsString(payload);
        } catch (Exception ex) {
            throw new FormatoArquivoInvalidoException("Não foi possível serializar a requisição para o pipeline de OCR.");
        }

        InvokeResponse response;
        try {
            InvokeRequest request = InvokeRequest.builder()
                    .functionName(lambdaCorrigirName)
                    .invocationType(InvocationType.REQUEST_RESPONSE)
                    .payload(SdkBytes.fromUtf8String(payloadJson))
                    .build();

            response = lambdaClient.invoke(request);
        } catch (SdkException ex) {
            log.error("OCR [{}]: Erro AWS SDK ao invocar Lambda [{}] no modo [{}]: {}",
                    correlationId, lambdaCorrigirName, modo, ex.getMessage());
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "O serviço de processamento de IA está temporariamente indisponível. Tente novamente em instantes."
            );
        }

        if (response.functionError() != null && !response.functionError().isBlank()) {
            log.error("OCR [{}]: Lambda [{}] retornou FunctionError [{}]",
                    correlationId, lambdaCorrigirName, response.functionError());
            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "Erro interno no pipeline serverless de OCR. Tente novamente em instantes."
            );
        }

        String rawResponse = response.payload() != null ? response.payload().asUtf8String() : null;
        if (rawResponse == null || rawResponse.isBlank()) {
            throw new FormatoArquivoInvalidoException("Resposta do processamento de IA inválida ou vazia.");
        }

        JsonNode root;
        try {
            root = objectMapper.readTree(rawResponse);
        } catch (Exception ex) {
            throw new FormatoArquivoInvalidoException("Estrutura do JSON retornado pela IA é inválida.");
        }

        boolean ok = root.path("ok").asBoolean(false);
        if (!ok) {
            String errorCode = root.path("errorCode").asText("GEMINI_UNAVAILABLE");
            String message = root.path("message").asText("Falha no pipeline de OCR.");
            log.warn("OCR [{}]: Lambda retornou erro controlado [{}]: {}", correlationId, errorCode, message);

            if ("SCHEMA_VALIDATION_FAILED".equals(errorCode) || "INVALID_PAYLOAD".equals(errorCode)) {
                throw new FormatoArquivoInvalidoException(message);
            }

            throw new ResponseStatusException(
                    HttpStatus.SERVICE_UNAVAILABLE,
                    "O serviço de IA está temporariamente indisponível. Por favor, tente novamente em instantes."
            );
        }

        JsonNode dataNode = root.path("data");
        if (dataNode.isMissingNode() || dataNode.isNull() || dataNode.isEmpty()) {
            throw new FormatoArquivoInvalidoException("Resposta do processamento de IA inválida ou vazia.");
        }

        try {
            OcrRespostaDTO.FichaAnamneseWrapperDTO ficha =
                    objectMapper.treeToValue(dataNode, OcrRespostaDTO.FichaAnamneseWrapperDTO.class);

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

    private void removerObjetoTemporarioSeguro(String key, String correlationId) {
        try {
            s3Client.deleteObject(DeleteObjectRequest.builder()
                    .bucket(bucketName)
                    .key(key)
                    .build());
        } catch (Exception ex) {
            log.warn("OCR [{}]: Não foi possível remover objeto temporário [{}] no S3 (Lifecycle 1d garantirá limpeza): {}",
                    correlationId, key, ex.getMessage());
        }
    }

    private static String resolverExtensao(String contentType) {
        return switch (contentType) {
            case "application/pdf" -> ".pdf";
            case "image/jpeg", "image/jpg" -> ".jpg";
            default -> ".png";
        };
    }
}
