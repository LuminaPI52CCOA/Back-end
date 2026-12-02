package com.lumina.backend.dto.usuario;

import com.lumina.backend.model.Perfil;
import com.lumina.backend.model.Usuario;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DisplayName("Testes unitários UsuarioMapper")
class UsuarioMapperTest {

    @Test
    @DisplayName("Deve retornar null para entradas nulas")
    void deveRetornarNull() {
        assertNull(UsuarioMapper.of((UsuarioCadastroRequest) null));
        assertNull(UsuarioMapper.of((UsuarioLoginDto) null));
        assertNull(UsuarioMapper.toDto((Usuario) null));
        assertNull(UsuarioMapper.toAcessoDto(null, false, null));
    }

    @Test
    @DisplayName("Deve converter UsuarioCadastroRequest para Usuario e UsuarioResponse sem campo senha")
    void deveConverterRequestEEntidade() {
        UsuarioCadastroRequest request = UsuarioCadastroRequest.builder()
                .nome("  Dr. Carlos  ")
                .cpf("123.456.789-01")
                .email("  CARLOS@Lumina.com ")
                .fkPerfil(2)
                .cro("  CRO-SP-111 ")
                .build();

        Usuario entidade = UsuarioMapper.of(request);
        assertNotNull(entidade);
        assertEquals("Dr. Carlos", entidade.getNome());
        assertEquals("12345678901", entidade.getCpf());
        assertEquals("carlos@lumina.com", entidade.getEmail());
        assertEquals(2, entidade.getPerfil().getIdPerfil());
        assertEquals("CRO-SP-111", entidade.getCro());
        assertTrue(entidade.getAtivo());
        assertTrue(entidade.isPrimeiroAcesso());

        entidade.setIdUsuario(1L);
        entidade.setPerfil(new Perfil(2, "Dentista"));
        entidade.setSenha("hash-secreto");

        List<UsuarioResponse> responses = UsuarioMapper.toDto(List.of(entidade));
        assertEquals(1, responses.size());
        UsuarioResponse dto = responses.get(0);
        assertEquals(1L, dto.idUsuario());
        assertEquals("Dr. Carlos", dto.nome());
        assertEquals("12345678901", dto.cpf());
        assertEquals("***.456.789-**", dto.cpfMascarado());
        assertEquals(2, dto.fkPerfil());
        assertEquals("Dentista", dto.perfil());
        assertTrue(dto.primeiroAcesso());

        boolean possuiCampoSenha = Arrays.stream(UsuarioResponse.class.getRecordComponents())
                .anyMatch(c -> "senha".equals(c.getName()));
        assertFalse(possuiCampoSenha, "UsuarioResponse não deve expor campo senha");
    }

    @Test
    @DisplayName("Deve converter métodos auxiliares de acesso, login, token, sessão e listagem")
    void deveConverterMetodosAuxiliares() {
        Usuario usuario = new Usuario();
        usuario.setIdUsuario(10L);
        usuario.setNome("Ana");
        usuario.setCpf("98765432100");
        usuario.setEmail("ana@lumina.com");
        usuario.setPerfil(new Perfil(3, "Recepcionista"));
        usuario.setAtivo(true);
        usuario.setPrimeiroAcesso(true);
        usuario.setDataDesativacao(LocalDateTime.of(2026, 11, 20, 10, 0));

        UsuarioLoginDto loginDto = new UsuarioLoginDto("  ANA@Lumina.com ", "123");
        Usuario fromLogin = UsuarioMapper.of(loginDto);
        assertEquals("ana@lumina.com", fromLogin.getEmail());

        UsuarioResponse modelDto = UsuarioMapper.toDto(usuario);
        assertEquals(10L, modelDto.idUsuario());
        assertEquals(3, modelDto.fkPerfil());
        assertEquals("***.654.321-**", modelDto.cpfMascarado());
        assertNotNull(modelDto.dataDesativacao());

        UsuarioAcessoResponse acessoDto = UsuarioMapper.toAcessoDto(usuario, false, "Falha no envio");
        assertFalse(acessoDto.emailEnviado());
        assertEquals("Falha no envio", acessoDto.avisoEmail());
        assertTrue(acessoDto.primeiroAcesso());

        UsuarioTokenDto tokenDto = UsuarioMapper.of(usuario, "jwt-token");
        assertEquals(10L, tokenDto.userId());
        assertEquals("RECEPCIONISTA", tokenDto.perfil());
        assertTrue(tokenDto.primeiroAcesso());
        assertEquals("jwt-token", tokenDto.token());

        UsuarioSessaoDto sessaoDto = UsuarioMapper.ofSessao(tokenDto);
        assertEquals(10L, sessaoDto.userId());
        assertEquals("ana@lumina.com", sessaoDto.email());
        assertEquals("RECEPCIONISTA", sessaoDto.perfil());
        assertTrue(sessaoDto.primeiroAcesso());

        usuario.setPrimeiroAcesso(false);
        UsuarioSessaoDto sessaoAtualizada = UsuarioMapper.toSessaoDto(usuario);
        assertFalse(sessaoAtualizada.primeiroAcesso());

        UsuarioListarDto listarDto = UsuarioMapper.of(usuario);
        assertEquals(10L, listarDto.id());
        assertEquals("Ana", listarDto.nome());

        assertNull(UsuarioMapper.mascararCpf(" "));
        assertEquals("***", UsuarioMapper.mascararCpf("123"));
    }
}
