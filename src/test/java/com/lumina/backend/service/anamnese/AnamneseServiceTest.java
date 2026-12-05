package com.lumina.backend.service.anamnese;

import com.lumina.backend.dto.anamnese.AnamneseMapper;
import com.lumina.backend.dto.anamnese.OcrRespostaDTO;
import com.lumina.backend.exception.AnamneseVazioException;
import com.lumina.backend.exception.EntidadeNaoEncontradaException;
import com.lumina.backend.exception.FormatoArquivoInvalidoException;
import com.lumina.backend.model.Anamnese;
import com.lumina.backend.repository.AnamneseRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.services.textract.TextractClient;
import software.amazon.awssdk.services.textract.model.Block;
import software.amazon.awssdk.services.textract.model.BlockType;
import software.amazon.awssdk.services.textract.model.DetectDocumentTextRequest;
import software.amazon.awssdk.services.textract.model.DetectDocumentTextResponse;

import java.io.IOException;
import java.time.LocalDate;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;

@ExtendWith(MockitoExtension.class)
class AnamneseServiceTest {

    @Mock
    private AnamneseRepository repository;

    @Mock
    private TextractClient textractClient;

    @Mock
    private OcrPipelineGateway ocrPipelineGateway;

    @Mock
    private AnamneseMapper anamneseMapper;

    @InjectMocks
    private AnamneseService anamneseService;

    private static OcrRespostaDTO.FichaAnamneseWrapperDTO criarFichaValida() {
        OcrRespostaDTO.PerguntasAnamneseDTO perguntas = new OcrRespostaDTO.PerguntasAnamneseDTO(
                new OcrRespostaDTO.DetalheRespostaDTO(true, "Uso de antibiotico"),
                new OcrRespostaDTO.DetalheRespostaDTO(false, null),
                new OcrRespostaDTO.DetalheRespostaDTO(true, "Dipirona"),
                new OcrRespostaDTO.DetalheRespostaDTO(false, null),
                new OcrRespostaDTO.DetalheRespostaDTO(true, null),
                new OcrRespostaDTO.DetalheRespostaDTO(false, null),
                new OcrRespostaDTO.DetalheRespostaDTO(true, null),
                new OcrRespostaDTO.DetalheRespostaDTO(true, "Roer unhas"),
                new OcrRespostaDTO.DetalheRespostaDTO(true, null),
                new OcrRespostaDTO.DetalheRespostaDTO(false, null),
                new OcrRespostaDTO.DetalheRespostaDTO(true, "Arritmia"),
                new OcrRespostaDTO.DetalheRespostaDTO(true, "12 por 8"),
                new OcrRespostaDTO.DetalheRespostaDTO(true, null),
                new OcrRespostaDTO.DetalheRespostaDTO(false, null)
        );
        return new OcrRespostaDTO.FichaAnamneseWrapperDTO(new OcrRespostaDTO.FichaAnamneseDTO(perguntas));
    }

    @Nested
    @DisplayName("Testes do metodo processImage")
    class ProcessarImagemTest {

        @Test
        @DisplayName("Deve processar imagem via Textract + OcrPipelineGateway e salvar anamnese corretamente")
        void deveProcessarImagemESalvarAnamneseCorretamente() throws IOException {
            MultipartFile arquivo = new MockMultipartFile(
                    "arquivo",
                    "anamnese.png",
                    "image/png",
                    "conteudo-imagem".getBytes()
            );

            DetectDocumentTextResponse respostaTextract = DetectDocumentTextResponse.builder()
                    .blocks(
                            Block.builder().blockType(BlockType.LINE).text("Pergunta 1").build(),
                            Block.builder().blockType(BlockType.LINE).text("Pergunta 2").build()
                    )
                    .build();

            Mockito.when(textractClient.detectDocumentText(any(DetectDocumentTextRequest.class)))
                    .thenReturn(respostaTextract);
            Mockito.when(ocrPipelineGateway.processarTextoOcr(eq("Pergunta 1\nPergunta 2"), anyString()))
                    .thenReturn(criarFichaValida());
            Mockito.when(repository.save(any(Anamnese.class)))
                    .thenAnswer(invocation -> invocation.getArgument(0));

            Anamnese resultado = anamneseService.processImage(arquivo, 1L);

            ArgumentCaptor<Anamnese> captor = ArgumentCaptor.forClass(Anamnese.class);
            Mockito.verify(repository, Mockito.times(1)).save(captor.capture());

            Anamnese anamneseSalva = captor.getValue();
            assertNotNull(resultado);
            assertNotNull(anamneseSalva.getDataAnamnese());
            assertEquals(LocalDate.now(), anamneseSalva.getDataAnamnese());
            assertEquals(true, anamneseSalva.getFazendoTratamento());
            assertEquals("Uso de antibiotico", anamneseSalva.getDescricaoTratamento());
            assertEquals(true, anamneseSalva.getAlergiaMedicamentos());
            assertEquals("Dipirona", anamneseSalva.getDescricaoAlergiaMedicamentos());
            assertEquals(true, anamneseSalva.getPressaoArterialNormal());
            assertEquals("12 por 8", anamneseSalva.getDescricaoPressaoArterial());
            assertEquals(true, anamneseSalva.getHistoricoDiabetes());
            assertEquals(false, anamneseSalva.getGestante());
            assertNotNull(anamneseSalva.getFkCliente());
            assertEquals(1L, anamneseSalva.getFkCliente().getIdCliente());

            Mockito.verify(textractClient, Mockito.times(1)).detectDocumentText(any(DetectDocumentTextRequest.class));
            Mockito.verify(ocrPipelineGateway, Mockito.times(1)).processarTextoOcr(eq("Pergunta 1\nPergunta 2"), anyString());
            Mockito.verify(ocrPipelineGateway, Mockito.never()).processarFallbackImagem(any(), any(), any());
        }

        @Test
        @DisplayName("Deve acionar processarFallbackImagem quando Textract lançar SdkException")
        void deveAcionarFallbackQuandoTextractFalhar() throws IOException {
            byte[] conteudo = "pdf-conteudo".getBytes();
            MultipartFile arquivo = new MockMultipartFile(
                    "arquivo",
                    "anamnese.pdf",
                    "application/pdf",
                    conteudo
            );

            Mockito.when(textractClient.detectDocumentText(any(DetectDocumentTextRequest.class)))
                    .thenThrow(SdkClientException.create("Textract indisponivel"));
            Mockito.when(ocrPipelineGateway.processarFallbackImagem(eq(conteudo), eq("application/pdf"), anyString()))
                    .thenReturn(criarFichaValida());
            Mockito.when(repository.save(any(Anamnese.class)))
                    .thenAnswer(invocation -> invocation.getArgument(0));

            Anamnese resultado = anamneseService.processImage(arquivo, 2L);

            assertNotNull(resultado);
            assertEquals(2L, resultado.getFkCliente().getIdCliente());
            assertEquals("12 por 8", resultado.getDescricaoPressaoArterial());
            Mockito.verify(ocrPipelineGateway, Mockito.times(1))
                    .processarFallbackImagem(eq(conteudo), eq("application/pdf"), anyString());
            Mockito.verify(ocrPipelineGateway, Mockito.never()).processarTextoOcr(anyString(), anyString());
        }

        @Test
        @DisplayName("Deve lancar excecao quando arquivo estiver vazio")
        void deveLancarExcecaoQuandoArquivoEstiverVazio() {
            MultipartFile arquivoVazio = new MockMultipartFile(
                    "arquivo",
                    "anamnese.png",
                    "image/png",
                    new byte[0]
            );

            assertThrows(AnamneseVazioException.class, () -> anamneseService.processImage(arquivoVazio));

            Mockito.verifyNoInteractions(textractClient);
            Mockito.verifyNoInteractions(ocrPipelineGateway);
            Mockito.verifyNoInteractions(repository);
        }

        @Test
        @DisplayName("Deve lancar excecao quando tipo de arquivo for invalido")
        void deveLancarExcecaoQuandoTipoArquivoInvalido() {
            MultipartFile arquivoInvalido = new MockMultipartFile(
                    "arquivo",
                    "script.sh",
                    "application/x-sh",
                    "echo 'hacked'".getBytes()
            );

            assertThrows(FormatoArquivoInvalidoException.class,
                    () -> anamneseService.processImage(arquivoInvalido));

            Mockito.verifyNoInteractions(textractClient);
            Mockito.verifyNoInteractions(ocrPipelineGateway);
            Mockito.verifyNoInteractions(repository);
        }

        @Test
        @DisplayName("Deve lancar excecao quando tamanho do arquivo exceder 10MB")
        void deveLancarExcecaoQuandoTamanhoExcederLimite() {
            MultipartFile arquivoGrande = Mockito.mock(MultipartFile.class);
            Mockito.when(arquivoGrande.isEmpty()).thenReturn(false);
            Mockito.when(arquivoGrande.getSize()).thenReturn(11L * 1024 * 1024);

            assertThrows(FormatoArquivoInvalidoException.class,
                    () -> anamneseService.processImage(arquivoGrande));

            Mockito.verifyNoInteractions(textractClient);
            Mockito.verifyNoInteractions(ocrPipelineGateway);
            Mockito.verifyNoInteractions(repository);
        }

        @Test
        @DisplayName("Deve lancar excecao quando retorno da IA for incompleto ou invalido")
        void deveLancarExcecaoQuandoRetornoIaInvalido() throws IOException {
            MultipartFile arquivo = new MockMultipartFile(
                    "arquivo",
                    "anamnese.png",
                    "image/png",
                    "conteudo".getBytes()
            );

            DetectDocumentTextResponse respostaTextract = DetectDocumentTextResponse.builder()
                    .blocks(Block.builder().blockType(BlockType.LINE).text("Texto").build())
                    .build();

            Mockito.when(textractClient.detectDocumentText(any(DetectDocumentTextRequest.class)))
                    .thenReturn(respostaTextract);
            Mockito.when(ocrPipelineGateway.processarTextoOcr(anyString(), anyString()))
                    .thenReturn(new OcrRespostaDTO.FichaAnamneseWrapperDTO(null));

            assertThrows(FormatoArquivoInvalidoException.class,
                    () -> anamneseService.processImage(arquivo));

            Mockito.verifyNoInteractions(repository);
        }
    }

    @Nested
    @DisplayName("Testes do metodo buscarPorId")
    class BuscarPorIdTest {

        @Test
        @DisplayName("Deve retornar anamnese quando id existir")
        void deveRetornarAnamneseQuandoIdExistir() {
            Anamnese anamnese = new Anamnese();
            anamnese.setIdAnamnese(10L);

            Mockito.when(repository.findById(anyInt()))
                    .thenReturn(Optional.of(anamnese));

            Anamnese resultado = anamneseService.buscarPorId(10);

            assertNotNull(resultado);
            assertEquals(10L, resultado.getIdAnamnese());
            Mockito.verify(repository, Mockito.times(1)).findById(10);
        }

        @Test
        @DisplayName("Deve lancar excecao quando id nao existir")
        void deveLancarExcecaoQuandoIdNaoExistir() {
            Mockito.when(repository.findById(anyInt()))
                    .thenReturn(Optional.empty());

            assertThrows(EntidadeNaoEncontradaException.class, () -> anamneseService.buscarPorId(99));

            Mockito.verify(repository, Mockito.times(1)).findById(99);
        }
    }
}
