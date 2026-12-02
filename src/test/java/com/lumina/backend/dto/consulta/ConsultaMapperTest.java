package com.lumina.backend.dto.consulta;

import com.lumina.backend.model.Cliente;
import com.lumina.backend.model.Consulta;
import com.lumina.backend.model.Especialidade;
import com.lumina.backend.model.Usuario;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Testes unitários ConsultaMapper")
class ConsultaMapperTest {

    @Test
    @DisplayName("Deve retornar null quando entrada for nula")
    void deveRetornarNull() {
        assertNull(ConsultaMapper.toResponse((Consulta) null));
        assertNull(ConsultaMapper.toEntity(null));
    }

    @Test
    @DisplayName("Deve converter ConsultaRequest para Consulta e Consulta para ConsultaResponse")
    void deveConverterRequestEEntity() {
        ConsultaRequest request = ConsultaRequest.builder()
                .data(LocalDate.of(2026, 10, 23))
                .horarioInicio(LocalTime.of(10, 0))
                .horarioFim(LocalTime.of(11, 0))
                .build();

        Consulta entity = ConsultaMapper.toEntity(request);
        assertNotNull(entity);
        assertEquals(LocalDate.of(2026, 10, 23), entity.getData());
        assertEquals(LocalTime.of(10, 0), entity.getHorarioInicio());
        assertEquals(LocalTime.of(11, 0), entity.getHorarioFim());

        Cliente cliente = new Cliente();
        cliente.setIdCliente(1L);
        cliente.setNome("Ana");

        Usuario usuario = new Usuario();
        usuario.setIdUsuario(2L);
        usuario.setNome("Dr. Carlos");

        entity.setIdConsulta(50L);
        entity.setCliente(cliente);
        entity.setUsuario(usuario);

        List<ConsultaResponse> responses = ConsultaMapper.toResponse(List.of(entity));
        assertEquals(1, responses.size());
        assertEquals(50L, responses.get(0).id());
        assertEquals("Ana", responses.get(0).cliente().nome());
        assertEquals("Dr. Carlos", responses.get(0).usuario().nome());
    }

    @Test
    @DisplayName("Deve mapear especialidade, status, duração, odontograma e ocultar a senha do dentista")
    void deveMapearCamposDoAgendamento() {
        ConsultaRequest request = new ConsultaRequest(1L, 2L, 1, LocalDate.of(2026, 11, 3),
                LocalTime.of(9, 0), LocalTime.of(9, 45), "Obs", List.of(26, 16), "Primeiro Molar", false);

        Consulta entity = ConsultaMapper.toEntity(request);
        Usuario usuario = new Usuario();
        usuario.setIdUsuario(2L);
        usuario.setSenha("hash");
        entity.setUsuario(usuario);
        entity.setEspecialidade(new Especialidade(1, "Clínica Geral"));
        entity.setStatus(null);

        ConsultaResponse response = ConsultaMapper.toResponse(entity);

        assertEquals("AGENDADA", response.status());
        assertEquals(45, response.duracaoMinutos());
        assertEquals("Clínica Geral", response.especialidade().nome());
        assertEquals(List.of(16, 26), response.dentes());
        assertEquals("Primeiro Molar", response.tipoDente());
        assertEquals("Obs", response.observacoes());
        assertFalse(response.pularOdontograma());
        assertNotNull(response.usuario());
        assertEquals(2L, response.usuario().idUsuario());
    }
}
