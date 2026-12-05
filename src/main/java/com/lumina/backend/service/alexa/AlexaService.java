package com.lumina.backend.service.alexa;

import com.lumina.backend.dto.alexa.*;
import com.lumina.backend.exception.EntidadeNaoEncontradaException;
import com.lumina.backend.model.Anamnese;
import com.lumina.backend.model.Cliente;
import com.lumina.backend.model.Consulta;
import com.lumina.backend.model.Usuario;
import com.lumina.backend.model.UsuarioAlexa;
import com.lumina.backend.repository.AnamneseRepository;
import com.lumina.backend.repository.ConsultaRepository;
import com.lumina.backend.repository.UsuarioAlexaRepository;
import com.lumina.backend.repository.UsuarioRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

@Slf4j
@Service
public class AlexaService {

    public static final ZoneId ZONE_SAO_PAULO = ZoneId.of("America/Sao_Paulo");
    private static final Locale LOCALE_PT_BR = Locale.forLanguageTag("pt-BR");
    private static final DateTimeFormatter FORMATO_HH_MM = DateTimeFormatter.ofPattern("HH:mm");
    private static final long JANELA_LIVRE_MINIMA_MINUTOS = 45L;
    private static final Set<String> STATUS_CANCELADA = Set.of("CANCELADA", "CANCELADO");
    private static final Set<String> STATUS_CONCLUIDA = Set.of("CONCLUIDA", "FINALIZADA");
    private static final Set<String> PREFIXOS_HONORIFICOS = Set.of("dr", "dr.", "dra", "dra.", "doutor", "doutora");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final UsuarioAlexaRepository usuarioAlexaRepository;
    private final UsuarioRepository usuarioRepository;
    private final ConsultaRepository consultaRepository;
    private final AnamneseRepository anamneseRepository;

    public AlexaService(UsuarioAlexaRepository usuarioAlexaRepository,
                        UsuarioRepository usuarioRepository,
                        ConsultaRepository consultaRepository,
                        AnamneseRepository anamneseRepository) {
        this.usuarioAlexaRepository = usuarioAlexaRepository;
        this.usuarioRepository = usuarioRepository;
        this.consultaRepository = consultaRepository;
        this.anamneseRepository = anamneseRepository;
    }

    @Transactional
    public AlexaGerarPinResponse gerarPin(Long idUsuario) {
        Usuario usuario = usuarioRepository.findById(idUsuario)
                .orElseThrow(() -> new EntidadeNaoEncontradaException("Usuário não encontrado"));

        String pin = String.format("%06d", RANDOM.nextInt(1000000));
        LocalDateTime expiracao = LocalDateTime.now(ZONE_SAO_PAULO).plusMinutes(10);

        Optional<UsuarioAlexa> vinculoOpt = usuarioAlexaRepository.findByUsuario_IdUsuarioAndAtivoTrue(idUsuario);
        UsuarioAlexa vinculo;
        if (vinculoOpt.isPresent()) {
            vinculo = vinculoOpt.get();
        } else {
            vinculo = new UsuarioAlexa();
            vinculo.setUsuario(usuario);
            vinculo.setAlexaUserId("pending-" + idUsuario + "-" + System.currentTimeMillis());
            vinculo.setApiEndpoint("https://api.amazonalexa.com");
            vinculo.setAtivo(false);
        }

        vinculo.setCodigoPareamento(pin);
        vinculo.setCodigoExpiracao(expiracao);
        usuarioAlexaRepository.save(vinculo);

        log.info("ALEXA: PIN [{}] gerado com sucesso para o usuario [{}] com validade ate [{}]", pin, usuario.getEmail(), expiracao);

        String instrucao = String.format("Diga à Alexa: 'Alexa, abra a Lumina e vincule o código %s'", pin);
        return new AlexaGerarPinResponse(pin, 10, instrucao);
    }

    @Transactional
    public AlexaVincularResponse vincular(AlexaVincularRequest request) {
        if (request.codigo() == null || request.codigo().isBlank()) {
            throw new IllegalArgumentException("Código de pareamento não informado");
        }

        UsuarioAlexa vinculo = usuarioAlexaRepository.findByCodigoPareamento(request.codigo().trim())
                .orElseThrow(() -> new EntidadeNaoEncontradaException("Código de pareamento inválido ou não encontrado"));

        if (vinculo.getCodigoExpiracao() != null && vinculo.getCodigoExpiracao().isBefore(LocalDateTime.now(ZONE_SAO_PAULO))) {
            throw new IllegalStateException("Código de pareamento expirado. Por favor, gere um novo código no painel Lumina.");
        }

        // Se o alexaUserId já estiver vinculado a outro registro antigo, desativa-o para manter unicidade
        Optional<UsuarioAlexa> vinculoExistente = usuarioAlexaRepository.findByAlexaUserIdAndAtivoTrue(request.alexaUserId());
        if (vinculoExistente.isPresent() && !vinculoExistente.get().getIdUsuarioAlexa().equals(vinculo.getIdUsuarioAlexa())) {
            UsuarioAlexa antigo = vinculoExistente.get();
            antigo.setAtivo(false);
            usuarioAlexaRepository.save(antigo);
            log.info("ALEXA: Desativando vinculo anterior para o alexaUserId [{}]", request.alexaUserId());
        }

        vinculo.setAlexaUserId(request.alexaUserId());
        if (request.apiEndpoint() != null && !request.apiEndpoint().isBlank()) {
            vinculo.setApiEndpoint(request.apiEndpoint());
        }
        vinculo.setCodigoPareamento(null);
        vinculo.setCodigoExpiracao(null);
        vinculo.setAtivo(true);
        usuarioAlexaRepository.save(vinculo);

        String dentistaNome = vinculo.getUsuario().getNome();
        log.info("ALEXA: Dispositivo [{}] vinculado com sucesso ao Dr(a). [{}]", request.alexaUserId(), dentistaNome);
        log.info("AUDIT: Dispositivo Alexa [{}] vinculado com sucesso ao dentista ID [{}] (Nome: [{}])",
                request.alexaUserId(), vinculo.getUsuario().getIdUsuario(), dentistaNome);

        return new AlexaVincularResponse(
                true,
                "Dispositivo Alexa vinculado com sucesso ao Dr(a). " + dentistaNome + "!",
                dentistaNome
        );
    }

    @Transactional(readOnly = true)
    public AlexaStatusResponse obterStatus(Long targetUserId) {
        Usuario dentista = usuarioRepository.findById(targetUserId)
                .orElseThrow(() -> new EntidadeNaoEncontradaException("Usuário não encontrado"));

        Optional<UsuarioAlexa> vinculoOpt = usuarioAlexaRepository.findByUsuario_IdUsuarioAndAtivoTrue(targetUserId);

        if (vinculoOpt.isPresent()) {
            UsuarioAlexa vinculo = vinculoOpt.get();
            boolean isPending = vinculo.getAlexaUserId() != null && vinculo.getAlexaUserId().startsWith("pending-");
            if (!isPending) {
                LocalDateTime vinculadoEm = vinculo.getAtualizadoEm() != null ? vinculo.getAtualizadoEm() : vinculo.getCriadoEm();
                return new AlexaStatusResponse(
                        true,
                        vinculo.getAlexaUserId(),
                        vinculo.getApiEndpoint(),
                        vinculadoEm,
                        dentista.getNome()
                );
            }
        }

        return new AlexaStatusResponse(
                false,
                null,
                null,
                null,
                dentista.getNome()
        );
    }

    @Transactional
    public String desconectar(Long targetUserId) {
        Usuario dentista = usuarioRepository.findById(targetUserId)
                .orElseThrow(() -> new EntidadeNaoEncontradaException("Usuário não encontrado"));

        UsuarioAlexa vinculo = usuarioAlexaRepository.findByUsuario_IdUsuarioAndAtivoTrue(targetUserId)
                .orElseThrow(() -> new EntidadeNaoEncontradaException("Nenhum dispositivo Alexa vinculado encontrado para este dentista"));

        String alexaUserId = vinculo.getAlexaUserId();
        vinculo.setAtivo(false);
        vinculo.setCodigoPareamento(null);
        vinculo.setCodigoExpiracao(null);
        usuarioAlexaRepository.save(vinculo);

        log.info("ALEXA: Dispositivo [{}] desconectado com sucesso do dentista ID [{}]", alexaUserId, targetUserId);
        return alexaUserId;
    }

    public Usuario resolverDentista(String alexaUserId, Long idUsuarioAutenticado) {
        if (alexaUserId != null && !alexaUserId.isBlank()) {
            return usuarioAlexaRepository.findByAlexaUserIdAndAtivoTrue(alexaUserId.trim())
                    .map(UsuarioAlexa::getUsuario)
                    .orElseThrow(() -> new EntidadeNaoEncontradaException(
                            "Dispositivo Alexa não vinculado. Por favor, gere o código de pareamento no painel web da Lumina e diga: 'vincular código seguido dos números'."
                    ));
        }

        if (idUsuarioAutenticado != null) {
            return usuarioRepository.findById(idUsuarioAutenticado)
                    .orElseThrow(() -> new EntidadeNaoEncontradaException("Usuário autenticado não encontrado"));
        }

        throw new IllegalStateException("Dentista não identificado para a consulta da Alexa");
    }

    public AlexaConsultaDto obterProximaConsulta(String alexaUserId, Long idUsuarioAutenticado) {
        Usuario dentista = resolverDentista(alexaUserId, idUsuarioAutenticado);
        LocalDate hoje = LocalDate.now(ZONE_SAO_PAULO);
        LocalTime agora = LocalTime.now(ZONE_SAO_PAULO);

        List<Consulta> proximas = consultaRepository.findProximasConsultas(dentista.getIdUsuario(), hoje, agora);

        if (proximas.isEmpty()) {
            String msgVoz = String.format("Doutor %s, você não possui mais consultas agendadas para hoje.", dentista.getNome());
            return new AlexaConsultaDto(null, null, hoje, null, null, null, msgVoz);
        }

        Consulta proxima = proximas.get(0);
        String clienteNome = (proxima.getCliente() != null) ? proxima.getCliente().getNome() : "paciente não informado";
        LocalTime inicio = proxima.getHorarioInicio();

        String msgVoz = String.format(
                "Doutor %s, sua próxima consulta é às %02d horas e %02d minutos com o paciente %s.",
                dentista.getNome(), inicio.getHour(), inicio.getMinute(), clienteNome
        );

        return new AlexaConsultaDto(
                proxima.getIdConsulta(),
                clienteNome,
                proxima.getData(),
                proxima.getHorarioInicio(),
                proxima.getHorarioFim(),
                proxima.getStatus(),
                msgVoz
        );
    }

    @Transactional(readOnly = true)
    public AlexaResumoDiaDto obterConsultasHoje(String alexaUserId, Long idUsuarioAutenticado) {
        LocalDate hoje = LocalDate.now(ZONE_SAO_PAULO);
        return obterResumoDia(alexaUserId, idUsuarioAutenticado, hoje, hoje, LocalTime.now(ZONE_SAO_PAULO));
    }

    @Transactional(readOnly = true)
    public AlexaResumoDiaDto obterConsultasAmanha(String alexaUserId, Long idUsuarioAutenticado) {
        LocalDate hoje = LocalDate.now(ZONE_SAO_PAULO);
        return obterResumoDia(alexaUserId, idUsuarioAutenticado, hoje.plusDays(1), hoje, LocalTime.now(ZONE_SAO_PAULO));
    }

    @Transactional(readOnly = true)
    public AlexaResumoDiaDto obterResumoDia(String alexaUserId, Long idUsuarioAutenticado, LocalDate dataAlvo) {
        LocalDate hoje = LocalDate.now(ZONE_SAO_PAULO);
        LocalDate destino = (dataAlvo != null) ? dataAlvo : hoje;
        return obterResumoDia(alexaUserId, idUsuarioAutenticado, destino, hoje, LocalTime.now(ZONE_SAO_PAULO));
    }

    AlexaResumoDiaDto obterConsultasHoje(
            String alexaUserId,
            Long idUsuarioAutenticado,
            LocalDate hoje,
            LocalTime agora
    ) {
        return obterResumoDia(alexaUserId, idUsuarioAutenticado, hoje, hoje, agora);
    }

    AlexaResumoDiaDto obterResumoDia(
            String alexaUserId,
            Long idUsuarioAutenticado,
            LocalDate dataAlvo,
            LocalDate hoje,
            LocalTime agora
    ) {
        Usuario dentista = resolverDentista(alexaUserId, idUsuarioAutenticado);
        String dentistaPrimeiroNome = extrairPrimeiroNomeDentista(dentista.getNome());
        boolean isAmanha = dataAlvo.isAfter(hoje);
        String tipoDia = isAmanha ? "AMANHA" : "HOJE";
        String dataReferencia = dataAlvo.toString();
        String horaAtual = agora.format(FORMATO_HH_MM);
        String periodoDia = calcularPeriodoDia(agora);
        String saudacaoDentista = dentistaPrimeiroNome.isBlank() ? "Doutor" : "Doutor " + dentistaPrimeiroNome;

        List<Consulta> consultas = consultaRepository.findTodasConsultasDoDiaComDetalhes(dentista.getIdUsuario(), dataAlvo);
        if (consultas == null || consultas.isEmpty()) {
            String msgVoz = isAmanha
                    ? String.format("%s, você não possui consultas agendadas para amanhã.", saudacaoDentista)
                    : String.format("%s, você não possui consultas agendadas para hoje.", saudacaoDentista);
            AlexaResumoDiaDto.ResumoNumerico resumoZerado = new AlexaResumoDiaDto.ResumoNumerico(0, 0, 0, 0, 0, 0);
            return new AlexaResumoDiaDto(
                    0,
                    null,
                    null,
                    null,
                    null,
                    msgVoz,
                    dentistaPrimeiroNome,
                    tipoDia,
                    dataReferencia,
                    horaAtual,
                    periodoDia,
                    resumoZerado,
                    null,
                    Collections.emptyList(),
                    null
            );
        }

        int total = consultas.size();
        int concluidas = 0;
        int canceladas = 0;
        int confirmadas = 0;
        int pendentesConfirmacao = 0;

        List<Consulta> naoCanceladas = new ArrayList<>();
        List<Consulta> consultasRestantesEntidades = new ArrayList<>();

        for (Consulta consulta : consultas) {
            String statusNorm = normalizarStatus(consulta.getStatus());

            if (STATUS_CANCELADA.contains(statusNorm)) {
                canceladas++;
                continue;
            }

            naoCanceladas.add(consulta);

            if ("CONFIRMADA".equals(statusNorm)) {
                confirmadas++;
            }

            if (!isAmanha && isConsultaConcluida(consulta, statusNorm, agora)) {
                concluidas++;
            } else {
                consultasRestantesEntidades.add(consulta);
                if (statusNorm.isEmpty() || "AGENDADA".equals(statusNorm)) {
                    pendentesConfirmacao++;
                }
            }
        }

        Map<Long, Anamnese> anamneseMaisRecentePorCliente = carregarAnamnesesMaisRecentesEmLote(consultasRestantesEntidades);

        List<AlexaResumoDiaDto.ConsultaResumoItem> consultasRestantes = new ArrayList<>(consultasRestantesEntidades.size());
        for (Consulta consulta : consultasRestantesEntidades) {
            Cliente cliente = consulta.getCliente();
            String primeiroNomePaciente = (cliente != null && cliente.getNome() != null && !cliente.getNome().isBlank())
                    ? extrairPrimeiroNome(cliente.getNome())
                    : "Paciente";

            Anamnese anamnese = (cliente != null && cliente.getIdCliente() != null)
                    ? anamneseMaisRecentePorCliente.get(cliente.getIdCliente())
                    : null;

            List<String> alertasCriticos = extrairAlertasCriticosPadronizados(anamnese);
            String statusNorm = normalizarStatus(consulta.getStatus());
            String statusExibicao = statusNorm.isEmpty() ? "AGENDADA" : statusNorm;
            String especialidade = (consulta.getEspecialidade() != null && consulta.getEspecialidade().getNome() != null)
                    ? consulta.getEspecialidade().getNome()
                    : null;

            consultasRestantes.add(new AlexaResumoDiaDto.ConsultaResumoItem(
                    formatarHoraMinuto(consulta.getHorarioInicio()),
                    formatarHoraMinuto(consulta.getHorarioFim()),
                    primeiroNomePaciente,
                    statusExibicao,
                    especialidade,
                    alertasCriticos
            ));
        }

        AlexaResumoDiaDto.ConsultaResumoItem proximaConsulta = consultasRestantes.isEmpty() ? null : consultasRestantes.get(0);
        Consulta proximaConsultaEntidade = consultasRestantesEntidades.isEmpty() ? null : consultasRestantesEntidades.get(0);

        List<Consulta> baseHorarios = naoCanceladas.isEmpty() ? consultas : naoCanceladas;
        LocalTime primeiroHorario = baseHorarios.get(0).getHorarioInicio();
        Consulta ultimaConsultaBase = baseHorarios.get(baseHorarios.size() - 1);
        LocalTime ultimoHorario = ultimaConsultaBase.getHorarioFim() != null
                ? ultimaConsultaBase.getHorarioFim()
                : ultimaConsultaBase.getHorarioInicio();

        String proximoPaciente = proximaConsulta != null ? proximaConsulta.primeiroNomePaciente() : null;
        LocalTime proximoHorario = proximaConsultaEntidade != null ? proximaConsultaEntidade.getHorarioInicio() : null;

        AlexaResumoDiaDto.JanelaLivre maiorJanelaLivre = calcularMaiorJanelaLivre(consultasRestantesEntidades);
        AlexaResumoDiaDto.ResumoNumerico resumoNumerico = new AlexaResumoDiaDto.ResumoNumerico(
                total,
                concluidas,
                consultasRestantes.size(),
                confirmadas,
                pendentesConfirmacao,
                canceladas
        );

        String mensagemVoz = montarMensagemVozFallback(
                saudacaoDentista,
                isAmanha,
                total,
                consultasRestantes.size(),
                proximoPaciente,
                proximoHorario
        );

        return new AlexaResumoDiaDto(
                total,
                primeiroHorario,
                ultimoHorario,
                proximoPaciente,
                proximoHorario,
                mensagemVoz,
                dentistaPrimeiroNome,
                tipoDia,
                dataReferencia,
                horaAtual,
                periodoDia,
                resumoNumerico,
                proximaConsulta,
                consultasRestantes,
                maiorJanelaLivre
        );
    }

    private static String montarMensagemVozFallback(
            String saudacaoDentista,
            boolean isAmanha,
            int total,
            int restantes,
            String proximoPaciente,
            LocalTime proximoHorario
    ) {
        if (isAmanha) {
            if (proximoPaciente != null && proximoHorario != null) {
                int qtdAtivas = restantes;
                String plural = qtdAtivas > 1 ? "s" : "";
                return String.format(
                        "%s, para amanhã você tem %d consulta%s agendada%s, começando às %02d horas e %02d minutos com %s.",
                        saudacaoDentista, qtdAtivas, plural, plural,
                        proximoHorario.getHour(), proximoHorario.getMinute(), proximoPaciente
                );
            }
            String plural = total > 1 ? "s" : "";
            return String.format(
                    "%s, para amanhã você não possui consultas ativas agendadas; todas as %d consulta%s registradas estão canceladas.",
                    saudacaoDentista, total, plural
            );
        }

        String plural = total > 1 ? "s" : "";
        StringBuilder msg = new StringBuilder();
        msg.append(String.format("%s, você tem %d consulta%s agendada%s hoje.",
                saudacaoDentista, total, plural, plural));

        if (proximoPaciente != null && proximoHorario != null) {
            msg.append(String.format(" A próxima é às %02d horas e %02d minutos com %s.",
                    proximoHorario.getHour(), proximoHorario.getMinute(), proximoPaciente));
        } else {
            msg.append(" Todas as consultas agendadas para hoje já foram concluídas ou já iniciaram.");
        }
        return msg.toString();
    }

    private Map<Long, Anamnese> carregarAnamnesesMaisRecentesEmLote(List<Consulta> consultasRestantes) {
        if (consultasRestantes == null || consultasRestantes.isEmpty()) {
            return Collections.emptyMap();
        }

        Set<Long> clienteIds = new LinkedHashSet<>();
        for (Consulta consulta : consultasRestantes) {
            if (consulta.getCliente() != null && consulta.getCliente().getIdCliente() != null) {
                clienteIds.add(consulta.getCliente().getIdCliente());
            }
        }

        if (clienteIds.isEmpty()) {
            return Collections.emptyMap();
        }

        List<Anamnese> anamneses = anamneseRepository.findByFkCliente_IdClienteInOrderByDataAnamneseDesc(clienteIds);
        if (anamneses == null || anamneses.isEmpty()) {
            return Collections.emptyMap();
        }

        Map<Long, Anamnese> maisRecentePorCliente = new LinkedHashMap<>();
        for (Anamnese anamnese : anamneses) {
            if (anamnese != null && anamnese.getFkCliente() != null && anamnese.getFkCliente().getIdCliente() != null) {
                maisRecentePorCliente.putIfAbsent(anamnese.getFkCliente().getIdCliente(), anamnese);
            }
        }
        return maisRecentePorCliente;
    }

    static List<String> extrairAlertasCriticosPadronizados(Anamnese ficha) {
        if (ficha == null) {
            return Collections.emptyList();
        }

        List<String> alertas = new ArrayList<>();
        if (Boolean.TRUE.equals(ficha.getAlergiaMedicamentos())) {
            alertas.add("alergia a medicamentos");
        }
        if (Boolean.TRUE.equals(ficha.getProblemaCardiaco())) {
            alertas.add("problema cardíaco");
        }
        if (Boolean.FALSE.equals(ficha.getPressaoArterialNormal())) {
            alertas.add("pressão arterial alterada");
        }
        if (Boolean.TRUE.equals(ficha.getSangramentoExcessivo())) {
            alertas.add("histórico de sangramento excessivo");
        }
        if (Boolean.TRUE.equals(ficha.getReacaoAnestesiaLocal())) {
            alertas.add("reação prévia a anestesia local");
        }
        if (Boolean.TRUE.equals(ficha.getGestante())) {
            alertas.add("paciente gestante");
        }
        if (Boolean.TRUE.equals(ficha.getHistoricoDiabetes())) {
            alertas.add("diabetes");
        }
        return alertas;
    }

    static String extrairPrimeiroNome(String nomeCompleto) {
        if (nomeCompleto == null || nomeCompleto.isBlank()) {
            return "";
        }
        String primeiroToken = nomeCompleto.trim().split("\\s+")[0];
        return capitalizar(primeiroToken);
    }

    static String extrairPrimeiroNomeDentista(String nomeCompleto) {
        if (nomeCompleto == null || nomeCompleto.isBlank()) {
            return "";
        }
        String[] tokens = nomeCompleto.trim().split("\\s+");
        if (tokens.length > 1 && PREFIXOS_HONORIFICOS.contains(tokens[0].toLowerCase(LOCALE_PT_BR))) {
            return capitalizar(tokens[1]);
        }
        return capitalizar(tokens[0]);
    }

    private static String capitalizar(String token) {
        if (token == null || token.isEmpty()) {
            return "";
        }
        String minusculo = token.toLowerCase(LOCALE_PT_BR);
        return minusculo.substring(0, 1).toUpperCase(LOCALE_PT_BR) + minusculo.substring(1);
    }

    static String calcularPeriodoDia(LocalTime hora) {
        int h = hora.getHour();
        if (h < 12) {
            return "MANHA";
        }
        if (h < 18) {
            return "TARDE";
        }
        return "NOITE";
    }

    private static String normalizarStatus(String status) {
        return status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
    }

    private static boolean isConsultaConcluida(Consulta consulta, String statusNorm, LocalTime agora) {
        if (STATUS_CONCLUIDA.contains(statusNorm)) {
            return true;
        }
        LocalTime referenciaFim = consulta.getHorarioFim() != null ? consulta.getHorarioFim() : consulta.getHorarioInicio();
        return referenciaFim != null && referenciaFim.isBefore(agora);
    }

    private static String formatarHoraMinuto(LocalTime horario) {
        return horario != null ? horario.format(FORMATO_HH_MM) : null;
    }

    static AlexaResumoDiaDto.JanelaLivre calcularMaiorJanelaLivre(List<Consulta> consultasRestantes) {
        if (consultasRestantes == null || consultasRestantes.size() < 2) {
            return null;
        }

        AlexaResumoDiaDto.JanelaLivre maiorJanela = null;
        for (int i = 0; i < consultasRestantes.size() - 1; i++) {
            LocalTime fimAtual = consultasRestantes.get(i).getHorarioFim();
            LocalTime inicioProxima = consultasRestantes.get(i + 1).getHorarioInicio();
            if (fimAtual == null || inicioProxima == null || !inicioProxima.isAfter(fimAtual)) {
                continue;
            }

            long duracaoMinutos = Duration.between(fimAtual, inicioProxima).toMinutes();
            if (duracaoMinutos >= JANELA_LIVRE_MINIMA_MINUTOS
                    && (maiorJanela == null || duracaoMinutos > maiorJanela.duracaoMinutos())) {
                maiorJanela = new AlexaResumoDiaDto.JanelaLivre(
                        fimAtual.format(FORMATO_HH_MM),
                        inicioProxima.format(FORMATO_HH_MM),
                        duracaoMinutos
                );
            }
        }

        return maiorJanela;
    }

    public AlexaAnamneseAlertaDto obterAlertaAnamneseProxima(String alexaUserId, Long idUsuarioAutenticado) {
        Usuario dentista = resolverDentista(alexaUserId, idUsuarioAutenticado);
        LocalDate hoje = LocalDate.now(ZONE_SAO_PAULO);
        LocalTime agora = LocalTime.now(ZONE_SAO_PAULO);

        List<Consulta> proximas = consultaRepository.findProximasConsultas(dentista.getIdUsuario(), hoje, agora);
        if (proximas.isEmpty()) {
            return new AlexaAnamneseAlertaDto(
                    null,
                    false,
                    Collections.emptyList(),
                    "Doutor, você não possui próxima consulta agendada para consultar o histórico médico."
            );
        }

        Consulta proxima = proximas.get(0);
        Cliente cliente = proxima.getCliente();
        if (cliente == null) {
            return new AlexaAnamneseAlertaDto(null, false, Collections.emptyList(), "Paciente da consulta não identificado.");
        }

        List<Anamnese> anamneses = anamneseRepository.findByFkCliente_IdClienteOrderByDataAnamneseDesc(cliente.getIdCliente());
        if (anamneses.isEmpty()) {
            String msg = String.format("O paciente %s não possui ficha de anamnese registrada no sistema.", cliente.getNome());
            return new AlexaAnamneseAlertaDto(cliente.getNome(), false, Collections.emptyList(), msg);
        }

        Anamnese ficha = anamneses.get(0);
        List<String> alertas = new ArrayList<>();

        if (Boolean.TRUE.equals(ficha.getAlergiaMedicamentos())) {
            String detalhe = (ficha.getDescricaoAlergiaMedicamentos() != null && !ficha.getDescricaoAlergiaMedicamentos().isBlank())
                    ? ficha.getDescricaoAlergiaMedicamentos() : "medicamento não especificado";
            alertas.add("alergia a " + detalhe);
        }

        if (Boolean.TRUE.equals(ficha.getProblemaCardiaco())) {
            String detalhe = (ficha.getDescricaoProblemaCardiaco() != null && !ficha.getDescricaoProblemaCardiaco().isBlank())
                    ? ficha.getDescricaoProblemaCardiaco() : "problema cardíaco";
            alertas.add(detalhe);
        }

        if (Boolean.FALSE.equals(ficha.getPressaoArterialNormal())) {
            String detalhe = (ficha.getDescricaoPressaoArterial() != null && !ficha.getDescricaoPressaoArterial().isBlank())
                    ? ficha.getDescricaoPressaoArterial() : "pressão arterial alterada";
            alertas.add(detalhe);
        }

        if (Boolean.TRUE.equals(ficha.getSangramentoExcessivo())) {
            alertas.add("histórico de sangramento excessivo");
        }

        if (Boolean.TRUE.equals(ficha.getReacaoAnestesiaLocal())) {
            alertas.add("reação prévia a anestesia local");
        }

        if (Boolean.TRUE.equals(ficha.getGestante())) {
            alertas.add("paciente gestante");
        }

        if (Boolean.TRUE.equals(ficha.getHistoricoDiabetes())) {
            alertas.add("diabetes");
        }

        if (alertas.isEmpty()) {
            String msg = String.format("O paciente %s não possui alertas médicos ou alergias críticas registradas na anamnese.", cliente.getNome());
            return new AlexaAnamneseAlertaDto(cliente.getNome(), false, Collections.emptyList(), msg);
        }

        String alertasTexto = String.join(", ", alertas);
        String msgVoz = String.format("Atenção Doutor: O paciente %s relatou: %s.", cliente.getNome(), alertasTexto);

        return new AlexaAnamneseAlertaDto(cliente.getNome(), true, alertas, msgVoz);
    }
}
