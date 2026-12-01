package com.lumina.backend.dto.cliente;

import com.lumina.backend.model.Cliente;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Testes unitários ClienteMapper")
class ClienteMapperTest {

    @Test
    @DisplayName("Deve retornar null para entradas nulas")
    void deveRetornarNull() {
        assertNull(ClienteMapper.toDto((Cliente) null));
        assertNull(ClienteMapper.toEntity(null));
    }

    @Test
    @DisplayName("Deve converter ClienteRequest para entidade Cliente")
    void deveConverterRequestParaEntity() {
        ClienteRequest request = ClienteRequest.builder()
                .idCliente(1L)
                .nome("Ana")
                .cpf("12345678900")
                .dataNascimento(LocalDate.of(1995, 5, 10))
                .sexo('F')
                .email("ana@lumina.com")
                .cep("09132000")
                .bairro("Vila Luzita")
                .build();

        Cliente entity = ClienteMapper.toEntity(request);
        assertNotNull(entity);
        assertEquals(1L, entity.getIdCliente());
        assertEquals("Ana", entity.getNome());
        assertEquals("12345678900", entity.getCpf());
        assertEquals("09132000", entity.getCep());
        assertEquals("Vila Luzita", entity.getBairro());
    }

    @Test
    @DisplayName("Deve manter bairro nulo quando omitido no ClienteRequest")
    void devePermitirBairroOpcionalNoRequest() {
        ClienteRequest request = ClienteRequest.builder()
                .idCliente(2L)
                .nome("Bruno")
                .cpf("98765432100")
                .build();

        Cliente entity = ClienteMapper.toEntity(request);
        assertNotNull(entity);
        assertNull(entity.getBairro());
    }

    @Test
    @DisplayName("Deve converter entidade Cliente com relações para ClienteResponse")
    void deveConverterParaDto() {
        Cliente indicacao = new Cliente();
        indicacao.setIdCliente(2L);

        Cliente responsavel = new Cliente();
        responsavel.setIdCliente(3L);

        Cliente cliente = new Cliente();
        cliente.setIdCliente(1L);
        cliente.setNome("Ana");
        cliente.setCpf("123");
        cliente.setCep("09010000");
        cliente.setBairro("Centro");
        cliente.setClienteIndicacao(indicacao);
        cliente.setResponsavel(responsavel);
        cliente.setGrauParentescoResponsavel("Mãe");

        List<ClienteResponse> responses = ClienteMapper.toDto(List.of(cliente));
        assertEquals(1, responses.size());
        assertEquals(1L, responses.get(0).idCliente());
        assertEquals("09010000", responses.get(0).cep());
        assertEquals("Centro", responses.get(0).bairro());
        assertEquals(2, responses.get(0).fkClienteIndicacao());
        assertEquals(3, responses.get(0).fkResponsavel());
        assertEquals("Mãe", responses.get(0).grauParentescoResponsavel());

        ClienteResponse enriquecido = responses.get(0).withEnriquecimento("Particular", List.of("Particular"), null);
        assertEquals("Centro", enriquecido.bairro());
    }
}
