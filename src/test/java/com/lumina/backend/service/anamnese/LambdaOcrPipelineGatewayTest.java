package com.lumina.backend.service.anamnese;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lumina.backend.dto.anamnese.OcrRespostaDTO;
import com.lumina.backend.exception.FormatoArquivoInvalidoException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.core.SdkBytes;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.lambda.LambdaClient;
import software.amazon.awssdk.services.lambda.model.InvocationType;
import software.amazon.awssdk.services.lambda.model.InvokeRequest;
import software.amazon.awssdk.services.lambda.model.InvokeResponse;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.DeleteObjectRequest;
import software.amazon.awssdk.services.s3.model.DeleteObjectResponse;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.PutObjectResponse;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class LambdaOcrPipelineGatewayTest {

    private static final String LAMBDA_NAME = "lumina-ocr-corrigir-transcricao-dev";
    private static final String BUCKET_NAME = "lumina-sptech-storage-dev";

    @Mock
    private LambdaClient lambdaClient;

    @Mock
    private S3Client s3Client;

    private ObjectMapper objectMapper;
    private LambdaOcrPipelineGateway gateway;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        gateway = new LambdaOcrPipelineGateway(lambdaClient, s3Client, objectMapper, LAMBDA_NAME, BUCKET_NAME);
    }

    private static String respostaLambdaSucesso() {
        return """
                {
                  "ok": true,
                  "correlationId": "corr-123",
                  "origem": "TEXTRACT_TEXT",
                  "data": {
                    "ficha_anamnese": {
                      "metadados": { "data_preenchimento": "03/12/2026" },
                      "perguntas": {
                        "q1_tratamento_medico": { "resposta_sim": true, "detalhes": "Losartana" },
                        "q2_dores_cabeca_face_ouvido_articulacao": { "resposta_sim": false },
                        "q3_alergia_medicamento": { "resposta_sim": true, "detalhes": "Dipirona" },
                        "q4_reacao_anestesia_local": { "resposta_sim": false },
                        "q5_sensibilidade_dentes": { "resposta_sim": false },
                        "q6_range_dentes_apertamento": { "resposta_sim": false },
                        "q7_gengiva_sangra_frequencia": { "resposta_sim": false },
                        "q8_tem_algum_habito": { "resposta_sim": false, "detalhes": null },
                        "q9_diabetico_ou_historico_familiar": { "resposta_sim": false },
                        "q10_sangramento_excessivo_cortes": { "resposta_sim": false },
                        "q11_problema_cardiaco": { "resposta_sim": false, "detalhes": null },
                        "q12_pressao_arterial_normal": { "resposta_sim": false, "detalhes": "Hipertensão controlada" },
                        "q13_desmaio_ataques_epilepsia_convulsao": { "resposta_sim": false },
                        "q14_esta_gravida": { "resposta_sim": false }
                      },
                      "declaracao_veracidade": true
                    }
                  }
                }
                """;
    }

    @Test
    @DisplayName("processarTextoOcr deve invocar Lambda em modo TEXTRACT_TEXT e desserializar FichaAnamneseWrapperDTO")
    void deveProcessarTextoOcrComSucesso() throws Exception {
        when(lambdaClient.invoke(any(InvokeRequest.class))).thenReturn(
                InvokeResponse.builder()
                        .payload(SdkBytes.fromUtf8String(respostaLambdaSucesso()))
                        .build()
        );

        OcrRespostaDTO.FichaAnamneseWrapperDTO ficha = gateway.processarTextoOcr("Texto OCR", "corr-123");

        ArgumentCaptor<InvokeRequest> captor = ArgumentCaptor.forClass(InvokeRequest.class);
        verify(lambdaClient).invoke(captor.capture());

        InvokeRequest sent = captor.getValue();
        assertEquals(LAMBDA_NAME, sent.functionName());
        assertEquals(InvocationType.REQUEST_RESPONSE, sent.invocationType());

        JsonNode payload = objectMapper.readTree(sent.payload().asUtf8String());
        assertEquals("corr-123", payload.get("correlationId").asText());
        assertEquals("TEXTRACT_TEXT", payload.get("mode").asText());
        assertEquals("Texto OCR", payload.get("ocrText").asText());

        assertNotNull(ficha);
        assertEquals("Losartana", ficha.fichaAnamnese().perguntas().q1().detalhes());
        assertEquals("Hipertensão controlada", ficha.fichaAnamnese().perguntas().q12().detalhes());
        verifyNoInteractions(s3Client);
    }

    @Test
    @DisplayName("processarFallbackImagem deve subir arquivo em ocr-temp/, invocar Lambda e apagar objeto no finally")
    void deveProcessarFallbackImagemERemoverObjetoNoFinally() throws Exception {
        when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenReturn(PutObjectResponse.builder().build());
        when(s3Client.deleteObject(any(DeleteObjectRequest.class)))
                .thenReturn(DeleteObjectResponse.builder().build());
        when(lambdaClient.invoke(any(InvokeRequest.class))).thenReturn(
                InvokeResponse.builder()
                        .payload(SdkBytes.fromUtf8String(respostaLambdaSucesso()))
                        .build()
        );

        OcrRespostaDTO.FichaAnamneseWrapperDTO ficha =
                gateway.processarFallbackImagem("pdf-bytes".getBytes(), "application/pdf", "uuid-fallback");

        assertNotNull(ficha);

        ArgumentCaptor<PutObjectRequest> putCaptor = ArgumentCaptor.forClass(PutObjectRequest.class);
        verify(s3Client).putObject(putCaptor.capture(), any(RequestBody.class));
        assertEquals(BUCKET_NAME, putCaptor.getValue().bucket());
        assertEquals("ocr-temp/uuid-fallback.pdf", putCaptor.getValue().key());
        assertEquals("application/pdf", putCaptor.getValue().contentType());

        ArgumentCaptor<InvokeRequest> invokeCaptor = ArgumentCaptor.forClass(InvokeRequest.class);
        verify(lambdaClient).invoke(invokeCaptor.capture());
        JsonNode payload = objectMapper.readTree(invokeCaptor.getValue().payload().asUtf8String());
        assertEquals("S3_IMAGE_FALLBACK", payload.get("mode").asText());
        assertEquals("ocr-temp/uuid-fallback.pdf", payload.get("s3").get("key").asText());

        ArgumentCaptor<DeleteObjectRequest> deleteCaptor = ArgumentCaptor.forClass(DeleteObjectRequest.class);
        verify(s3Client, times(1)).deleteObject(deleteCaptor.capture());
        assertEquals("ocr-temp/uuid-fallback.pdf", deleteCaptor.getValue().key());
    }

    @Test
    @DisplayName("processarFallbackImagem deve apagar objeto temporário no S3 mesmo quando a Lambda falhar")
    void deveRemoverObjetoS3MesmoQuandoLambdaFalhar() {
        when(s3Client.putObject(any(PutObjectRequest.class), any(RequestBody.class)))
                .thenReturn(PutObjectResponse.builder().build());
        when(s3Client.deleteObject(any(DeleteObjectRequest.class)))
                .thenReturn(DeleteObjectResponse.builder().build());
        when(lambdaClient.invoke(any(InvokeRequest.class)))
                .thenThrow(SdkClientException.create("Timeout na Lambda"));

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> gateway.processarFallbackImagem("img".getBytes(), "image/png", "uuid-fail")
        );

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatusCode());
        verify(s3Client, times(1)).deleteObject(any(DeleteObjectRequest.class));
    }

    @Test
    @DisplayName("Deve mapear GEMINI_UNAVAILABLE para 503 e SCHEMA_VALIDATION_FAILED para 400 (FormatoArquivoInvalidoException)")
    void deveMapearErrosControladosCorretamente() {
        when(lambdaClient.invoke(any(InvokeRequest.class))).thenReturn(
                InvokeResponse.builder()
                        .payload(SdkBytes.fromUtf8String("""
                                {"ok": false, "correlationId": "c1", "errorCode": "GEMINI_UNAVAILABLE", "message": "Indisponível"}
                                """))
                        .build()
        );

        ResponseStatusException err503 = assertThrows(
                ResponseStatusException.class,
                () -> gateway.processarTextoOcr("ocr", "c1")
        );
        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, err503.getStatusCode());

        when(lambdaClient.invoke(any(InvokeRequest.class))).thenReturn(
                InvokeResponse.builder()
                        .payload(SdkBytes.fromUtf8String("""
                                {"ok": false, "correlationId": "c2", "errorCode": "SCHEMA_VALIDATION_FAILED", "message": "Schema inválido"}
                                """))
                        .build()
        );

        assertThrows(
                FormatoArquivoInvalidoException.class,
                () -> gateway.processarTextoOcr("ocr", "c2")
        );
    }
}
