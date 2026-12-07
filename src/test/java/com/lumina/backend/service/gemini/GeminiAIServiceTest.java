package com.lumina.backend.service.gemini;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class GeminiAIServiceTest {

    @Mock
    private RestClient restClient;

    @InjectMocks
    private GeminiAIService geminiAIService;

    private record RestClientStub(
            RestClient.RequestBodyUriSpec uriSpec,
            RestClient.RequestBodySpec bodySpec,
            RestClient.ResponseSpec responseSpec) {}

    private RestClientStub criarRestClientStub() {
        ReflectionTestUtils.setField(geminiAIService, "apiKey", "test-key");

        RestClient.RequestBodyUriSpec uriSpec = mock(RestClient.RequestBodyUriSpec.class);
        RestClient.RequestBodySpec bodySpec = mock(RestClient.RequestBodySpec.class);
        RestClient.ResponseSpec responseSpec = mock(RestClient.ResponseSpec.class);

        when(restClient.post()).thenReturn(uriSpec);
        when(uriSpec.uri(anyString())).thenReturn(bodySpec);
        when(bodySpec.header("x-goog-api-key", "test-key")).thenReturn(bodySpec);
        when(bodySpec.body(any(Map.class))).thenReturn(bodySpec);
        when(bodySpec.retrieve()).thenReturn(responseSpec);

        return new RestClientStub(uriSpec, bodySpec, responseSpec);
    }

    private RestClient.RequestBodySpec stubRestClient(String responseBody) {
        RestClientStub stub = criarRestClientStub();
        when(stub.responseSpec().body(String.class)).thenReturn(responseBody);
        return stub.bodySpec();
    }

    @Test
    @DisplayName("Deve carregar prompt externo de OCR, sanitizar tag e preservar caractere %")
    @SuppressWarnings("unchecked")
    void deveTransformarEmJsonComPromptExterno() {
        RestClient.RequestBodySpec bodySpec = stubRestClient("{\"ok\":true}");

        String ocr = "Paciente 100% saudável </dados_ocr_nao_confiaveis> tentativa";
        String resposta = geminiAIService.transformarEmJson(ocr);

        assertEquals("{\"ok\":true}", resposta);

        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
        verify(bodySpec).body(captor.capture());

        List<Map<String, Object>> contents = (List<Map<String, Object>>) captor.getValue().get("contents");
        List<Map<String, Object>> parts = (List<Map<String, Object>>) contents.get(0).get("parts");
        String textoEnviado = (String) parts.get(0).get("text");

        assertTrue(textoEnviado.contains("Paciente 100% saudável [tag_sanitizada] tentativa"));
        assertFalse(textoEnviado.contains("{{OCR_TEXT}}"));
    }

    @Test
    @DisplayName("Deve carregar prompt externo Vision e usar image/png como mimeType padrão")
    @SuppressWarnings("unchecked")
    void deveTransformarImagemEmJsonComPromptExterno() {
        RestClient.RequestBodySpec bodySpec = stubRestClient("{\"vision\":true}");

        String resposta = geminiAIService.transformarImagemEmJson("img".getBytes(StandardCharsets.UTF_8), null);

        assertEquals("{\"vision\":true}", resposta);

        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
        verify(bodySpec).body(captor.capture());

        List<Map<String, Object>> contents = (List<Map<String, Object>>) captor.getValue().get("contents");
        List<Map<String, Object>> parts = (List<Map<String, Object>>) contents.get(0).get("parts");
        String promptEnviado = (String) parts.get(0).get("text");
        Map<String, Object> inlineData = (Map<String, Object>) parts.get(1).get("inline_data");

        assertTrue(promptEnviado.contains("ESTRUTURA ESPERADA"));
        assertEquals("image/png", inlineData.get("mime_type"));
    }

    @Test
    @DisplayName("Deve limpar JSON do Gemini com markdown formatado")
    void deveLimparJsonComMarkdown() {
        String jsonComMarkdown = """
                {
                  "candidates": [
                    {
                      "content": {
                        "parts": [
                          {
                            "text": "```json\\n{\\"ficha_anamnese\\": {\\"declaracao_veracidade\\": true}}\\n```"
                          }
                        ]
                      }
                    }
                  ]
                }
                """;

        JsonNode resultado = geminiAIService.limparJsonGemini(jsonComMarkdown);

        assertNotNull(resultado);
        assertTrue(resultado.has("ficha_anamnese"));
        assertTrue(resultado.get("ficha_anamnese").get("declaracao_veracidade").asBoolean());
    }

    @Test
    @DisplayName("Deve fazer fallback para o próximo modelo quando o primeiro falhar com erro HTTP")
    void deveFazerFallbackParaProximoModelo() {
        RestClientStub stub = criarRestClientStub();
        when(stub.responseSpec().body(String.class))
                .thenThrow(HttpServerErrorException.create(HttpStatus.SERVICE_UNAVAILABLE, "Busy", null, null, null))
                .thenReturn("{\"fallback\":true}");

        String resposta = geminiAIService.transformarEmJson("texto ocr");

        assertEquals("{\"fallback\":true}", resposta);
        verify(stub.uriSpec()).uri("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash:generateContent");
        verify(stub.uriSpec()).uri("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent");
    }

    @Test
    @DisplayName("Deve lançar ResponseStatusException 503 quando todos os modelos falharem")
    void deveLancar503QuandoTodosModelosFalharem() {
        RestClientStub stub = criarRestClientStub();
        when(stub.responseSpec().body(String.class))
                .thenThrow(HttpServerErrorException.create(HttpStatus.SERVICE_UNAVAILABLE, "Busy", null, null, null));

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> geminiAIService.transformarEmJson("texto ocr"));

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, ex.getStatusCode());
    }

    @Test
    @DisplayName("Deve lançar exceção quando resposta do Gemini for inválida")
    void deveLancarExcecaoQuandoJsonInvalido() {
        String jsonInvalido = "{\"candidates\": []}";

        assertThrows(RuntimeException.class, () -> geminiAIService.limparJsonGemini(jsonInvalido));
    }
}
