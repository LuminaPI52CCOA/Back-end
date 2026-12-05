package com.lumina.backend.service.alexa;

import com.lumina.backend.dto.alexa.*;
import com.lumina.backend.exception.EntidadeNaoEncontradaException;
import com.lumina.backend.model.*;
import com.lumina.backend.repository.AnamneseRepository;
import com.lumina.backend.repository.ConsultaRepository;
import com.lumina.backend.repository.UsuarioAlexaRepository;
import com.lumina.backend.repository.UsuarioRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AlexaServiceTest {

    @Mock
    private UsuarioAlexaRepository usuarioAlexaRepository;

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private ConsultaRepository consultaRepository;

    @Mock
    private AnamneseRepository anamneseRepository;

    @InjectMocks
    private AlexaService alexaService;

    @Nested
    @DisplayName("1. Testes de Geração de PIN")
    class GerarPinTest {

        @Test
        @DisplayName("Deve gerar PIN de 6 dígitos com validade de 10 minutos")
        void deveGerarPinComSucesso() {
            Usuario usuario = new Usuario();
            usuario.setIdUsuario(1L);
            usuario.setNome("Dra. Paula");
            usuario.setEmail("paula@lumina.com");

            when(usuarioRepository.findById(1L)).thenReturn(Optional.of(usuario));
            when(usuarioAlexaRepository.findByUsuario_IdUsuarioAndAtivoTrue(1L)).thenReturn(Optional.empty());
            when(usuarioAlexaRepository.save(any(UsuarioAlexa.class))).thenAnswer(i -> i.getArgument(0));

            AlexaGerarPinResponse response = alexaService.gerarPin(1L);

            assertNotNull(response);
            assertNotNull(response.codigo());
            assertEquals(6, response.codigo().length());
            assertEquals(10, response.expiraEmMinutos());
            assertTrue(response.mensagem().contains(response.codigo()));
            verify(usuarioAlexaRepository).save(any(UsuarioAlexa.class));
        }

        @Test
        @DisplayName("Deve lançar exceção se usuário não for encontrado")
        void deveLancarExcecaoSeUsuarioNaoExistir() {
            when(usuarioRepository.findById(99L)).thenReturn(Optional.empty());

            assertThrows(EntidadeNaoEncontradaException.class, () -> alexaService.gerarPin(99L));
        }
    }

    @Nested
    @DisplayName("2. Testes de Pareamento / Vínculo")
    class VincularTest {

        @Test
        @DisplayName("Deve vincular dispositivo com código PIN válido")
        void deveVincularComSucesso() {
            Usuario usuario = new Usuario();
            usuario.setIdUsuario(1L);
            usuario.setNome("Dr. Roberto");

            UsuarioAlexa vinculo = new UsuarioAlexa();
            vinculo.setIdUsuarioAlexa(10L);
            vinculo.setUsuario(usuario);
            vinculo.setCodigoPareamento("123456");
            vinculo.setCodigoExpiracao(LocalDateTime.now(AlexaService.ZONE_SAO_PAULO).plusMinutes(5));
            vinculo.setAtivo(false);

            when(usuarioAlexaRepository.findByCodigoPareamento("123456")).thenReturn(Optional.of(vinculo));
            when(usuarioAlexaRepository.findByAlexaUserIdAndAtivoTrue("amzn1.ask.account.TEST")).thenReturn(Optional.empty());
            when(usuarioAlexaRepository.save(any(UsuarioAlexa.class))).thenAnswer(i -> i.getArgument(0));

            AlexaVincularRequest request = new AlexaVincularRequest("123456", "amzn1.ask.account.TEST", "https://api.amazonalexa.com");
            AlexaVincularResponse response = alexaService.vincular(request);

            assertNotNull(response);
            assertTrue(response.sucesso());
            assertEquals("Dr. Roberto", response.dentistaNome());
            assertEquals("amzn1.ask.account.TEST", vinculo.getAlexaUserId());
            assertTrue(vinculo.getAtivo());
            assertNull(vinculo.getCodigoPareamento());
        }

        @Test
        @DisplayName("Deve falhar se o código de pareamento estiver expirado")
        void deveFalharSePinExpirado() {
            Usuario usuario = new Usuario();
            usuario.setNome("Dr. Roberto");

            UsuarioAlexa vinculo = new UsuarioAlexa();
            vinculo.setUsuario(usuario);
            vinculo.setCodigoPareamento("123456");
            vinculo.setCodigoExpiracao(LocalDateTime.now(AlexaService.ZONE_SAO_PAULO).minusMinutes(1));

            when(usuarioAlexaRepository.findByCodigoPareamento("123456")).thenReturn(Optional.of(vinculo));

            AlexaVincularRequest request = new AlexaVincularRequest("123456", "amzn1.ask.account.TEST", "https://api.amazonalexa.com");

            assertThrows(IllegalStateException.class, () -> alexaService.vincular(request));
        }

        @Test
        @DisplayName("Deve falhar se o código de pareamento não for encontrado")
        void deveFalharSePinInvalido() {
            when(usuarioAlexaRepository.findByCodigoPareamento("000000")).thenReturn(Optional.empty());

            AlexaVincularRequest request = new AlexaVincularRequest("000000", "amzn1.ask.account.TEST", "https://api.amazonalexa.com");

            assertThrows(EntidadeNaoEncontradaException.class, () -> alexaService.vincular(request));
        }
    }

    @Nested
    @DisplayName("3. Testes de Próxima Consulta")
    class ProximaConsultaTest {

        @Test
        @DisplayName("Deve retornar mensagem de voz com detalhes da próxima consulta")
        void deveRetornarProximaConsulta() {
            Usuario usuario = new Usuario();
            usuario.setIdUsuario(2L);
            usuario.setNome("Dr. Lucas");

            UsuarioAlexa vinculo = new UsuarioAlexa();
            vinculo.setUsuario(usuario);
            vinculo.setAlexaUserId("amzn1.ask.account.LUCAS");
            vinculo.setAtivo(true);

            Cliente cliente = new Cliente();
            cliente.setIdCliente(5L);
            cliente.setNome("Maria Silva");

            Consulta consulta = new Consulta();
            consulta.setIdConsulta(100L);
            consulta.setUsuario(usuario);
            consulta.setCliente(cliente);
            consulta.setData(LocalDate.now());
            consulta.setHorarioInicio(LocalTime.of(15, 30));
            consulta.setHorarioFim(LocalTime.of(16, 0));
            consulta.setStatus("AGENDADA");

            when(usuarioAlexaRepository.findByAlexaUserIdAndAtivoTrue("amzn1.ask.account.LUCAS")).thenReturn(Optional.of(vinculo));
            when(consultaRepository.findProximasConsultas(eq(2L), any(LocalDate.class), any(LocalTime.class)))
                    .thenReturn(List.of(consulta));

            AlexaConsultaDto dto = alexaService.obterProximaConsulta("amzn1.ask.account.LUCAS", null);

            assertNotNull(dto);
            assertEquals(100L, dto.idConsulta());
            assertEquals("Maria Silva", dto.pacienteNome());
            assertTrue(dto.mensagemVoz().contains("15 horas e 30 minutos"));
            assertTrue(dto.mensagemVoz().contains("Maria Silva"));
        }

        @Test
        @DisplayName("Deve informar por voz quando não houver mais consultas hoje")
        void deveInformarQuandoSemConsultasRestantes() {
            Usuario usuario = new Usuario();
            usuario.setIdUsuario(2L);
            usuario.setNome("Dr. Lucas");

            UsuarioAlexa vinculo = new UsuarioAlexa();
            vinculo.setUsuario(usuario);
            vinculo.setAlexaUserId("amzn1.ask.account.LUCAS");

            when(usuarioAlexaRepository.findByAlexaUserIdAndAtivoTrue("amzn1.ask.account.LUCAS")).thenReturn(Optional.of(vinculo));
            when(consultaRepository.findProximasConsultas(eq(2L), any(LocalDate.class), any(LocalTime.class)))
                    .thenReturn(Collections.emptyList());

            AlexaConsultaDto dto = alexaService.obterProximaConsulta("amzn1.ask.account.LUCAS", null);

            assertNotNull(dto);
            assertNull(dto.idConsulta());
            assertTrue(dto.mensagemVoz().contains("não possui mais consultas agendadas para hoje"));
        }
    }

    @Nested
    @DisplayName("4. Testes de Alertas de Anamnese")
    class AlertaAnamneseTest {

        @Test
        @DisplayName("Deve extrair alergias e condições de risco da anamnese do próximo paciente")
        void deveExtrairAlertasMedicos() {
            Usuario usuario = new Usuario();
            usuario.setIdUsuario(3L);
            usuario.setNome("Dra. Fernanda");

            UsuarioAlexa vinculo = new UsuarioAlexa();
            vinculo.setUsuario(usuario);

            Cliente cliente = new Cliente();
            cliente.setIdCliente(10L);
            cliente.setNome("Joao Pedro");

            Consulta consulta = new Consulta();
            consulta.setUsuario(usuario);
            consulta.setCliente(cliente);

            Anamnese ficha = new Anamnese();
            ficha.setAlergiaMedicamentos(true);
            ficha.setDescricaoAlergiaMedicamentos("Dipirona");
            ficha.setProblemaCardiaco(true);
            ficha.setDescricaoProblemaCardiaco("Sopro no coração");

            when(usuarioAlexaRepository.findByAlexaUserIdAndAtivoTrue("amzn1.alexa")).thenReturn(Optional.of(vinculo));
            when(consultaRepository.findProximasConsultas(eq(3L), any(LocalDate.class), any(LocalTime.class)))
                    .thenReturn(List.of(consulta));
            when(anamneseRepository.findByFkCliente_IdClienteOrderByDataAnamneseDesc(10L))
                    .thenReturn(List.of(ficha));

            AlexaAnamneseAlertaDto alerta = alexaService.obterAlertaAnamneseProxima("amzn1.alexa", null);

            assertNotNull(alerta);
            assertTrue(alerta.possuiRestricoes());
            assertEquals("Joao Pedro", alerta.pacienteNome());
            assertTrue(alerta.alertas().contains("alergia a Dipirona"));
            assertTrue(alerta.alertas().contains("Sopro no coração"));
            assertTrue(alerta.mensagemVoz().contains("Dipirona"));
        }
    }

    @Nested
    @DisplayName("5. Testes de Consulta de Status")
    class StatusTest {

        @Test
        @DisplayName("Deve retornar status conectado quando houver dispositivo ativo")
        void deveRetornarStatusConectado() {
            Usuario usuario = new Usuario();
            usuario.setIdUsuario(1L);
            usuario.setNome("Dr. Ricardo");

            UsuarioAlexa vinculo = new UsuarioAlexa();
            vinculo.setUsuario(usuario);
            vinculo.setAlexaUserId("amzn1.ask.account.RICARDO");
            vinculo.setApiEndpoint("https://api.amazonalexa.com");
            vinculo.setAtivo(true);
            vinculo.setCriadoEm(LocalDateTime.now().minusDays(1));
            vinculo.setAtualizadoEm(LocalDateTime.now().minusHours(2));

            when(usuarioRepository.findById(1L)).thenReturn(Optional.of(usuario));
            when(usuarioAlexaRepository.findByUsuario_IdUsuarioAndAtivoTrue(1L)).thenReturn(Optional.of(vinculo));

            AlexaStatusResponse status = alexaService.obterStatus(1L);

            assertNotNull(status);
            assertTrue(status.conectado());
            assertEquals("amzn1.ask.account.RICARDO", status.alexaUserId());
            assertEquals("https://api.amazonalexa.com", status.apiEndpoint());
            assertEquals("Dr. Ricardo", status.dentistaNome());
            assertNotNull(status.vinculadoEm());
        }

        @Test
        @DisplayName("Deve retornar status não conectado quando não houver dispositivo ativo")
        void deveRetornarStatusNaoConectado() {
            Usuario usuario = new Usuario();
            usuario.setIdUsuario(2L);
            usuario.setNome("Dra. Beatriz");

            when(usuarioRepository.findById(2L)).thenReturn(Optional.of(usuario));
            when(usuarioAlexaRepository.findByUsuario_IdUsuarioAndAtivoTrue(2L)).thenReturn(Optional.empty());

            AlexaStatusResponse status = alexaService.obterStatus(2L);

            assertNotNull(status);
            assertFalse(status.conectado());
            assertNull(status.alexaUserId());
            assertNull(status.vinculadoEm());
            assertEquals("Dra. Beatriz", status.dentistaNome());
        }

        @Test
        @DisplayName("Deve lançar EntidadeNaoEncontradaException quando usuário não existir ao consultar status")
        void deveLancarExcecaoQuandoUsuarioNaoExistirAoConsultarStatus() {
            when(usuarioRepository.findById(99L)).thenReturn(Optional.empty());

            assertThrows(EntidadeNaoEncontradaException.class, () -> alexaService.obterStatus(99L));
        }
    }

    @Nested
    @DisplayName("6. Testes de Desconexão")
    class DesconectarTest {

        @Test
        @DisplayName("Deve desconectar dispositivo com sucesso")
        void deveDesconectarComSucesso() {
            Usuario usuario = new Usuario();
            usuario.setIdUsuario(1L);
            usuario.setNome("Dr. Ricardo");

            UsuarioAlexa vinculo = new UsuarioAlexa();
            vinculo.setIdUsuarioAlexa(10L);
            vinculo.setUsuario(usuario);
            vinculo.setAlexaUserId("amzn1.ask.account.RICARDO");
            vinculo.setAtivo(true);

            when(usuarioRepository.findById(1L)).thenReturn(Optional.of(usuario));
            when(usuarioAlexaRepository.findByUsuario_IdUsuarioAndAtivoTrue(1L)).thenReturn(Optional.of(vinculo));

            String alexaUserId = alexaService.desconectar(1L);

            assertEquals("amzn1.ask.account.RICARDO", alexaUserId);
            assertFalse(vinculo.getAtivo());
            assertNull(vinculo.getCodigoPareamento());
            assertNull(vinculo.getCodigoExpiracao());
            verify(usuarioAlexaRepository).save(vinculo);
        }

        @Test
        @DisplayName("Deve lançar EntidadeNaoEncontradaException quando não houver vínculo ativo para desconectar")
        void deveLancarExcecaoQuandoSemVinculoParaDesconectar() {
            Usuario usuario = new Usuario();
            usuario.setIdUsuario(2L);

            when(usuarioRepository.findById(2L)).thenReturn(Optional.of(usuario));
            when(usuarioAlexaRepository.findByUsuario_IdUsuarioAndAtivoTrue(2L)).thenReturn(Optional.empty());

            assertThrows(EntidadeNaoEncontradaException.class, () -> alexaService.desconectar(2L));
        }

        @Test
        @DisplayName("Deve lançar EntidadeNaoEncontradaException quando usuário não existir ao desconectar")
        void deveLancarExcecaoQuandoUsuarioNaoExistirAoDesconectar() {
            when(usuarioRepository.findById(99L)).thenReturn(Optional.empty());

            assertThrows(EntidadeNaoEncontradaException.class, () -> alexaService.desconectar(99L));
        }
    }

    @Nested
    @DisplayName("7. Testes de Resumo Diário Enriquecido (Consultas Hoje)")
    class ResumoDiarioTest {

        private UsuarioAlexa criarVinculoDentista(Long idUsuario, String nomeDentista, String alexaUserId) {
            Usuario dentista = new Usuario();
            dentista.setIdUsuario(idUsuario);
            dentista.setNome(nomeDentista);

            UsuarioAlexa vinculo = new UsuarioAlexa();
            vinculo.setUsuario(dentista);
            vinculo.setAlexaUserId(alexaUserId);
            vinculo.setAtivo(true);
            return vinculo;
        }

        private Consulta criarConsulta(Long id, Cliente cliente, Usuario dentista, LocalDate data,
                                       LocalTime inicio, LocalTime fim, String status, String especialidadeNome) {
            Consulta c = new Consulta();
            c.setIdConsulta(id);
            c.setCliente(cliente);
            c.setUsuario(dentista);
            c.setData(data);
            c.setHorarioInicio(inicio);
            c.setHorarioFim(fim);
            c.setStatus(status);
            if (especialidadeNome != null) {
                c.setEspecialidade(new Especialidade(1, especialidadeNome));
            }
            return c;
        }

        @Test
        @DisplayName("Dia sem consultas (total == 0) deve retornar resumo zerado, periodoDia e mensagemVoz determinística")
        void deveRetornarResumoQuandoDiaSemConsultas() {
            UsuarioAlexa vinculo = criarVinculoDentista(10L, "Dr. Carlos Eduardo", "amzn1.alexa.carlos");
            LocalDate data = LocalDate.of(2026, 12, 3);
            LocalTime hora = LocalTime.of(8, 30);

            when(usuarioAlexaRepository.findByAlexaUserIdAndAtivoTrue("amzn1.alexa.carlos"))
                    .thenReturn(Optional.of(vinculo));
            when(consultaRepository.findTodasConsultasDoDiaComDetalhes(10L, data))
                    .thenReturn(Collections.emptyList());

            AlexaResumoDiaDto dto = alexaService.obterConsultasHoje("amzn1.alexa.carlos", null, data, hora);

            assertEquals(0, dto.totalConsultas());
            assertNull(dto.primeiroHorario());
            assertNull(dto.ultimoHorario());
            assertNull(dto.proximoPaciente());
            assertNull(dto.proximoHorario());
            assertEquals("Doutor Carlos, você não possui consultas agendadas para hoje.", dto.mensagemVoz());
            assertEquals("Carlos", dto.dentistaPrimeiroNome());
            assertEquals("HOJE", dto.tipoDia());
            assertEquals("2026-12-03", dto.dataReferencia());
            assertEquals("08:30", dto.horaAtual());
            assertEquals("MANHA", dto.periodoDia());
            assertNotNull(dto.resumoNumerico());
            assertEquals(0, dto.resumoNumerico().total());
            assertEquals(0, dto.resumoNumerico().concluidas());
            assertEquals(0, dto.resumoNumerico().restantes());
            assertNull(dto.proximaConsulta());
            assertTrue(dto.consultasRestantes().isEmpty());
            assertNull(dto.maiorJanelaLivre());
            verifyNoInteractions(anamneseRepository);
        }

        @Test
        @DisplayName("Meio do dia com misto de status deve calcular contagens exatas, janela livre >= 45 min e alertas em lote sem N+1")
        void deveCalcularResumoCompletoSemNPlusOneEPseudonimizado() {
            UsuarioAlexa vinculo = criarVinculoDentista(10L, "Carlos Silva", "amzn1.alexa.carlos");
            Usuario dentista = vinculo.getUsuario();
            LocalDate data = LocalDate.of(2026, 12, 3);
            LocalTime agora = LocalTime.of(13, 45);

            Cliente maria = new Cliente();
            maria.setIdCliente(101L);
            maria.setNome("maria aparecida souza");

            Cliente joao = new Cliente();
            joao.setIdCliente(102L);
            joao.setNome("JOÃO PEDRO FERREIRA");

            Cliente ana = new Cliente();
            ana.setIdCliente(103L);
            ana.setNome("Ana Beatriz Costa");

            Cliente pedro = new Cliente();
            pedro.setIdCliente(104L);
            pedro.setNome("Pedro Henrique");

            // 1 concluída por status, 1 concluída por horário passado, 1 cancelada, 3 restantes (2 confirmadas, 1 agendada)
            List<Consulta> consultas = List.of(
                    criarConsulta(1L, pedro, dentista, data, LocalTime.of(9, 0), LocalTime.of(10, 0), "CONCLUIDA", "Limpeza"),
                    criarConsulta(2L, pedro, dentista, data, LocalTime.of(10, 30), LocalTime.of(11, 30), "CONFIRMADA", "Avaliação"),
                    criarConsulta(3L, pedro, dentista, data, LocalTime.of(12, 0), LocalTime.of(12, 30), "CANCELADA", "Retorno"),
                    criarConsulta(4L, maria, dentista, data, LocalTime.of(14, 0), LocalTime.of(15, 0), "CONFIRMADA", "Endodontia"),
                    criarConsulta(5L, joao, dentista, data, LocalTime.of(16, 0), LocalTime.of(16, 45), "AGENDADA", "Avaliação"),
                    criarConsulta(6L, ana, dentista, data, LocalTime.of(17, 0), LocalTime.of(17, 30), "CONFIRMADA", "Limpeza")
            );

            // Duas anamneses para Maria (deve considerar apenas a primeira / mais recente) + 1 para João
            Anamnese anamneseMariaRecente = new Anamnese();
            anamneseMariaRecente.setFkCliente(maria);
            anamneseMariaRecente.setDataAnamnese(LocalDate.of(2026, 11, 20));
            anamneseMariaRecente.setAlergiaMedicamentos(true);
            anamneseMariaRecente.setDescricaoAlergiaMedicamentos("Dipirona sódica 500mg - texto sensível");
            anamneseMariaRecente.setReacaoAnestesiaLocal(true);

            Anamnese anamneseMariaAntiga = new Anamnese();
            anamneseMariaAntiga.setFkCliente(maria);
            anamneseMariaAntiga.setDataAnamnese(LocalDate.of(2025, 1, 10));
            anamneseMariaAntiga.setGestante(true);

            Anamnese anamneseJoao = new Anamnese();
            anamneseJoao.setFkCliente(joao);
            anamneseJoao.setDataAnamnese(LocalDate.of(2026, 10, 5));
            anamneseJoao.setSangramentoExcessivo(true);
            anamneseJoao.setPressaoArterialNormal(false);
            anamneseJoao.setDescricaoPressaoArterial("Hipertensão estágio 2");

            when(usuarioAlexaRepository.findByAlexaUserIdAndAtivoTrue("amzn1.alexa.carlos"))
                    .thenReturn(Optional.of(vinculo));
            when(consultaRepository.findTodasConsultasDoDiaComDetalhes(10L, data))
                    .thenReturn(consultas);
            when(anamneseRepository.findByFkCliente_IdClienteInOrderByDataAnamneseDesc(any()))
                    .thenReturn(List.of(anamneseMariaRecente, anamneseMariaAntiga, anamneseJoao));

            AlexaResumoDiaDto dto = alexaService.obterConsultasHoje("amzn1.alexa.carlos", null, data, agora);

            // Campos legados retrocompatíveis
            assertEquals(6, dto.totalConsultas());
            assertEquals(LocalTime.of(9, 0), dto.primeiroHorario());
            assertEquals(LocalTime.of(17, 30), dto.ultimoHorario());
            assertEquals("Maria", dto.proximoPaciente());
            assertEquals(LocalTime.of(14, 0), dto.proximoHorario());
            assertTrue(dto.mensagemVoz().contains("Doutor Carlos"));
            assertTrue(dto.mensagemVoz().contains("Maria"));
            assertFalse(dto.mensagemVoz().contains("aparecida"));

            // Metadados temporais
            assertEquals("Carlos", dto.dentistaPrimeiroNome());
            assertEquals("HOJE", dto.tipoDia());
            assertEquals("2026-12-03", dto.dataReferencia());
            assertEquals("13:45", dto.horaAtual());
            assertEquals("TARDE", dto.periodoDia());

            // Contagens numéricas exatas
            assertEquals(6, dto.resumoNumerico().total());
            assertEquals(2, dto.resumoNumerico().concluidas());
            assertEquals(3, dto.resumoNumerico().restantes());
            assertEquals(3, dto.resumoNumerico().confirmadas());
            assertEquals(1, dto.resumoNumerico().pendentesConfirmacao());
            assertEquals(1, dto.resumoNumerico().canceladas());

            // Próxima consulta e consultas restantes (pseudonimização LGPD estrita)
            assertEquals(3, dto.consultasRestantes().size());
            assertNotNull(dto.proximaConsulta());
            assertEquals("Maria", dto.proximaConsulta().primeiroNomePaciente());
            assertEquals("14:00", dto.proximaConsulta().horarioInicio());
            assertEquals("15:00", dto.proximaConsulta().horarioFim());
            assertEquals("Endodontia", dto.proximaConsulta().especialidade());
            assertEquals(
                    List.of("alergia a medicamentos", "reação prévia a anestesia local"),
                    dto.proximaConsulta().alertasCriticos()
            );
            // Não deve incluir alertas da anamnese antiga nem texto livre
            assertFalse(dto.proximaConsulta().alertasCriticos().contains("paciente gestante"));
            assertTrue(dto.proximaConsulta().alertasCriticos().stream().noneMatch(a -> a.contains("Dipirona")));

            AlexaResumoDiaDto.ConsultaResumoItem itemJoao = dto.consultasRestantes().get(1);
            assertEquals("João", itemJoao.primeiroNomePaciente());
            assertEquals(
                    List.of("pressão arterial alterada", "histórico de sangramento excessivo"),
                    itemJoao.alertasCriticos()
            );
            assertTrue(itemJoao.alertasCriticos().stream().noneMatch(a -> a.contains("Hipertensão")));

            AlexaResumoDiaDto.ConsultaResumoItem itemAna = dto.consultasRestantes().get(2);
            assertEquals("Ana", itemAna.primeiroNomePaciente());
            assertTrue(itemAna.alertasCriticos().isEmpty());

            // Maior janela livre: 15:00 -> 16:00 (60 min) vs 16:45 -> 17:00 (15 min)
            assertNotNull(dto.maiorJanelaLivre());
            assertEquals("15:00", dto.maiorJanelaLivre().inicio());
            assertEquals("16:00", dto.maiorJanelaLivre().fim());
            assertEquals(60L, dto.maiorJanelaLivre().duracaoMinutos());

            // Garante busca em lote única (sem N+1)
            verify(anamneseRepository, times(1)).findByFkCliente_IdClienteInOrderByDataAnamneseDesc(any());
            verify(anamneseRepository, never()).findByFkCliente_IdClienteOrderByDataAnamneseDesc(any());
        }

        @Test
        @DisplayName("Deve retornar maiorJanelaLivre nula quando todos os intervalos entre consultas restantes forem menores que 45 minutos")
        void deveRetornarJanelaLivreNulaQuandoMenorQue45Minutos() {
            UsuarioAlexa vinculo = criarVinculoDentista(10L, "Dra. Paula Lima", "amzn1.alexa.paula");
            Usuario dentista = vinculo.getUsuario();
            LocalDate data = LocalDate.of(2026, 12, 3);
            LocalTime agora = LocalTime.of(18, 10);

            Cliente c1 = new Cliente();
            c1.setIdCliente(201L);
            c1.setNome("Lucas Mendes");

            Cliente c2 = new Cliente();
            c2.setIdCliente(202L);
            c2.setNome("Carla Dias");

            List<Consulta> consultas = List.of(
                    criarConsulta(10L, c1, dentista, data, LocalTime.of(18, 30), LocalTime.of(19, 0), "CONFIRMADA", "Limpeza"),
                    criarConsulta(11L, c2, dentista, data, LocalTime.of(19, 30), LocalTime.of(20, 0), "CONFIRMADA", "Retorno")
            );

            when(usuarioAlexaRepository.findByAlexaUserIdAndAtivoTrue("amzn1.alexa.paula"))
                    .thenReturn(Optional.of(vinculo));
            when(consultaRepository.findTodasConsultasDoDiaComDetalhes(10L, data))
                    .thenReturn(consultas);
            when(anamneseRepository.findByFkCliente_IdClienteInOrderByDataAnamneseDesc(any()))
                    .thenReturn(Collections.emptyList());

            AlexaResumoDiaDto dto = alexaService.obterConsultasHoje("amzn1.alexa.paula", null, data, agora);

            assertEquals("NOITE", dto.periodoDia());
            assertEquals("Paula", dto.dentistaPrimeiroNome());
            assertEquals("HOJE", dto.tipoDia());
            assertNull(dto.maiorJanelaLivre());
            assertEquals(2, dto.resumoNumerico().restantes());
        }

        @Test
        @DisplayName("Dia de amanhã sem consultas (total == 0) deve retornar tipoDia AMANHA e mensagemVoz no futuro")
        void deveRetornarResumoQuandoAmanhaSemConsultas() {
            UsuarioAlexa vinculo = criarVinculoDentista(10L, "Dr. Carlos Eduardo", "amzn1.alexa.carlos");
            LocalDate hoje = LocalDate.of(2026, 12, 5);
            LocalDate amanha = LocalDate.of(2026, 12, 6);
            LocalTime agora = LocalTime.of(19, 30);

            when(usuarioAlexaRepository.findByAlexaUserIdAndAtivoTrue("amzn1.alexa.carlos"))
                    .thenReturn(Optional.of(vinculo));
            when(consultaRepository.findTodasConsultasDoDiaComDetalhes(10L, amanha))
                    .thenReturn(Collections.emptyList());

            AlexaResumoDiaDto dto = alexaService.obterResumoDia("amzn1.alexa.carlos", null, amanha, hoje, agora);

            assertEquals(0, dto.totalConsultas());
            assertEquals("AMANHA", dto.tipoDia());
            assertEquals("2026-12-06", dto.dataReferencia());
            assertEquals("19:30", dto.horaAtual());
            assertEquals("NOITE", dto.periodoDia());
            assertEquals("Carlos", dto.dentistaPrimeiroNome());
            assertEquals("Doutor Carlos, você não possui consultas agendadas para amanhã.", dto.mensagemVoz());
            assertNotNull(dto.resumoNumerico());
            assertEquals(0, dto.resumoNumerico().total());
            assertEquals(0, dto.resumoNumerico().concluidas());
            assertEquals(0, dto.resumoNumerico().restantes());
            assertNull(dto.proximaConsulta());
            assertTrue(dto.consultasRestantes().isEmpty());
            verifyNoInteractions(anamneseRepository);
        }

        @Test
        @DisplayName("Dia de amanhã com consultas deve retornar concluidas == 0, todas não-canceladas em restantes e proximaConsulta igual à 1ª de amanhã")
        void deveCalcularResumoDeAmanhaComConcluidasZeroEPrimeiraConsulta() {
            UsuarioAlexa vinculo = criarVinculoDentista(10L, "Carlos Silva", "amzn1.alexa.carlos");
            Usuario dentista = vinculo.getUsuario();
            LocalDate hoje = LocalDate.of(2026, 12, 5);
            LocalDate amanha = LocalDate.of(2026, 12, 6);
            // Mesmo já sendo 19:00 de hoje, consultas às 09:00 de amanhã NÃO são concluídas!
            LocalTime agora = LocalTime.of(19, 0);

            Cliente maria = new Cliente();
            maria.setIdCliente(301L);
            maria.setNome("Maria Oliveira");

            Cliente joao = new Cliente();
            joao.setIdCliente(302L);
            joao.setNome("João Santos");

            Cliente cancelado = new Cliente();
            cancelado.setIdCliente(303L);
            cancelado.setNome("Pedro Lima");

            List<Consulta> consultasAmanha = List.of(
                    criarConsulta(20L, maria, dentista, amanha, LocalTime.of(9, 0), LocalTime.of(10, 0), "CONFIRMADA", "Endodontia"),
                    criarConsulta(21L, cancelado, dentista, amanha, LocalTime.of(10, 30), LocalTime.of(11, 0), "CANCELADA", "Retorno"),
                    criarConsulta(22L, joao, dentista, amanha, LocalTime.of(11, 30), LocalTime.of(12, 30), "AGENDADA", "Avaliação")
            );

            Anamnese anamneseMaria = new Anamnese();
            anamneseMaria.setFkCliente(maria);
            anamneseMaria.setAlergiaMedicamentos(true);
            anamneseMaria.setDescricaoAlergiaMedicamentos("Penicilina");

            when(usuarioAlexaRepository.findByAlexaUserIdAndAtivoTrue("amzn1.alexa.carlos"))
                    .thenReturn(Optional.of(vinculo));
            when(consultaRepository.findTodasConsultasDoDiaComDetalhes(10L, amanha))
                    .thenReturn(consultasAmanha);
            when(anamneseRepository.findByFkCliente_IdClienteInOrderByDataAnamneseDesc(any()))
                    .thenReturn(List.of(anamneseMaria));

            AlexaResumoDiaDto dto = alexaService.obterResumoDia("amzn1.alexa.carlos", null, amanha, hoje, agora);

            assertEquals("AMANHA", dto.tipoDia());
            assertEquals("2026-12-06", dto.dataReferencia());
            assertEquals("NOITE", dto.periodoDia());
            assertEquals(3, dto.totalConsultas());
            assertEquals(LocalTime.of(9, 0), dto.primeiroHorario());
            assertEquals(LocalTime.of(12, 30), dto.ultimoHorario());
            assertEquals("Maria", dto.proximoPaciente());
            assertEquals(LocalTime.of(9, 0), dto.proximoHorario());

            // Concluídas sempre 0 para amanhã; todas as não-canceladas em restantes
            assertEquals(3, dto.resumoNumerico().total());
            assertEquals(0, dto.resumoNumerico().concluidas());
            assertEquals(2, dto.resumoNumerico().restantes());
            assertEquals(1, dto.resumoNumerico().confirmadas());
            assertEquals(1, dto.resumoNumerico().pendentesConfirmacao());
            assertEquals(1, dto.resumoNumerico().canceladas());

            assertNotNull(dto.proximaConsulta());
            assertEquals("Maria", dto.proximaConsulta().primeiroNomePaciente());
            assertEquals("09:00", dto.proximaConsulta().horarioInicio());
            assertEquals(List.of("alergia a medicamentos"), dto.proximaConsulta().alertasCriticos());
            assertTrue(dto.proximaConsulta().alertasCriticos().stream().noneMatch(a -> a.contains("Penicilina")));

            // Maior janela livre entre 10:00 (fim Maria) e 11:30 (início João) = 90 min
            assertNotNull(dto.maiorJanelaLivre());
            assertEquals("10:00", dto.maiorJanelaLivre().inicio());
            assertEquals("11:30", dto.maiorJanelaLivre().fim());
            assertEquals(90L, dto.maiorJanelaLivre().duracaoMinutos());

            assertEquals(
                    "Doutor Carlos, para amanhã você tem 2 consultas agendadas, começando às 09 horas e 00 minutos com Maria.",
                    dto.mensagemVoz()
            );

            verify(anamneseRepository, times(1)).findByFkCliente_IdClienteInOrderByDataAnamneseDesc(any());
        }
    }
}
