package com.lumina.backend.dto.alexa;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalTime;
import java.util.List;

@Schema(description = "Resumo da agenda do dia (hoje ou amanhã) para a Alexa")
public record AlexaResumoDiaDto(
        @Schema(description = "Quantidade total de consultas agendadas para o dia consultado", example = "8")
        int totalConsultas,
        @Schema(description = "Horário da primeira consulta do dia", example = "09:00:00")
        LocalTime primeiroHorario,
        @Schema(description = "Horário da última consulta do dia", example = "17:30:00")
        LocalTime ultimoHorario,
        @Schema(description = "Primeiro nome do próximo paciente a ser atendido", example = "Maria")
        String proximoPaciente,
        @Schema(description = "Horário do próximo atendimento", example = "14:00:00")
        LocalTime proximoHorario,
        @Schema(description = "Texto determinístico otimizado para reprodução por voz na Alexa (fallback)", example = "Doutor Carlos, você tem 8 consultas agendadas hoje. A próxima é às 14 horas e 00 minutos com Maria.")
        String mensagemVoz,
        @Schema(description = "Primeiro nome do dentista", example = "Carlos")
        String dentistaPrimeiroNome,
        @Schema(description = "Tipo do dia consultado (HOJE ou AMANHA)", example = "HOJE")
        String tipoDia,
        @Schema(description = "Data de referência da agenda (ISO-8601)", example = "2026-12-03")
        String dataReferencia,
        @Schema(description = "Hora atual de referência (HH:mm)", example = "13:45")
        String horaAtual,
        @Schema(description = "Período do dia (MANHA, TARDE ou NOITE)", example = "TARDE")
        String periodoDia,
        @Schema(description = "Contagens consolidadas das consultas do dia")
        ResumoNumerico resumoNumerico,
        @Schema(description = "Detalhes minimizados da próxima consulta restante (ou primeira consulta de amanhã)")
        ConsultaResumoItem proximaConsulta,
        @Schema(description = "Lista de consultas restantes no dia (minimizadas para LGPD)")
        List<ConsultaResumoItem> consultasRestantes,
        @Schema(description = "Maior janela livre restante no expediente (>= 45 min), ou null")
        JanelaLivre maiorJanelaLivre
) {
    public AlexaResumoDiaDto(
            int totalConsultas,
            LocalTime primeiroHorario,
            LocalTime ultimoHorario,
            String proximoPaciente,
            LocalTime proximoHorario,
            String mensagemVoz
    ) {
        this(totalConsultas, primeiroHorario, ultimoHorario, proximoPaciente, proximoHorario, mensagemVoz,
                null, "HOJE", null, null, null, null, null, List.of(), null);
    }

    @Schema(description = "Resumo numérico das consultas do dia")
    public record ResumoNumerico(
            @Schema(description = "Total de consultas registradas no dia", example = "8")
            int total,
            @Schema(description = "Consultas concluídas/finalizadas ou já encerradas pelo horário", example = "4")
            int concluidas,
            @Schema(description = "Consultas ainda restantes no dia", example = "3")
            int restantes,
            @Schema(description = "Consultas confirmadas entre as não canceladas", example = "6")
            int confirmadas,
            @Schema(description = "Consultas restantes ainda pendentes de confirmação", example = "1")
            int pendentesConfirmacao,
            @Schema(description = "Consultas canceladas no dia", example = "1")
            int canceladas
    ) {
    }

    @Schema(description = "Item de consulta restante com dados minimizados (LGPD)")
    public record ConsultaResumoItem(
            @Schema(description = "Horário de início (HH:mm)", example = "14:00")
            String horarioInicio,
            @Schema(description = "Horário de término (HH:mm)", example = "15:00")
            String horarioFim,
            @Schema(description = "Apenas o primeiro nome do paciente", example = "Maria")
            String primeiroNomePaciente,
            @Schema(description = "Status da consulta", example = "CONFIRMADA")
            String status,
            @Schema(description = "Especialidade ou procedimento associado", example = "Endodontia")
            String especialidade,
            @Schema(description = "Alertas clínicos padronizados da anamnese mais recente")
            List<String> alertasCriticos
    ) {
    }

    @Schema(description = "Maior janela livre restante entre consultas (>= 45 minutos)")
    public record JanelaLivre(
            @Schema(description = "Início da janela livre (HH:mm)", example = "15:00")
            String inicio,
            @Schema(description = "Fim da janela livre (HH:mm)", example = "16:00")
            String fim,
            @Schema(description = "Duração da janela em minutos", example = "60")
            long duracaoMinutos
    ) {
    }
}
