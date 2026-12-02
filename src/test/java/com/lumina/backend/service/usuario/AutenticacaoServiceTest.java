package com.lumina.backend.service.usuario;

import com.lumina.backend.dto.usuario.UsuarioDetalhesDto;
import com.lumina.backend.model.Perfil;
import com.lumina.backend.model.Usuario;
import com.lumina.backend.repository.UsuarioRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UsernameNotFoundException;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("Testes unitários AutenticacaoService")
class AutenticacaoServiceTest {

    @Mock
    private UsuarioRepository usuarioRepository;

    @InjectMocks
    private AutenticacaoService service;

    @Test
    @DisplayName("Deve retornar UserDetails refletindo ativo, primeiroAcesso e expiração quando o usuário existir")
    void deveRetornarUserDetailsQuandoUsuarioExistir() {
        Perfil perfil = new Perfil(2, "Dentista");
        LocalDateTime expiraEm = LocalDateTime.of(2026, 11, 25, 10, 0);

        Usuario usuario = new Usuario();
        usuario.setIdUsuario(7L);
        usuario.setNome("Ana");
        usuario.setEmail("ana@lumina.com");
        usuario.setSenha("hash");
        usuario.setPerfil(perfil);
        usuario.setAtivo(true);
        usuario.setPrimeiroAcesso(true);
        usuario.setSenhaTemporariaExpiraEm(expiraEm);

        when(usuarioRepository.findByEmailIgnoreCase("ana@lumina.com")).thenReturn(Optional.of(usuario));

        UserDetails details = service.loadUserByUsername("  ANA@Lumina.com ");

        UsuarioDetalhesDto detalhes = assertInstanceOf(UsuarioDetalhesDto.class, details);
        assertEquals("ana@lumina.com", detalhes.getUsername());
        assertEquals("hash", detalhes.getPassword());
        assertEquals("ROLE_DENTISTA", detalhes.getAuthorities().iterator().next().getAuthority());
        assertTrue(detalhes.isEnabled());
        assertTrue(detalhes.isPrimeiroAcesso());
        assertEquals(expiraEm, detalhes.senhaTemporariaExpiraEm());
    }

    @Test
    @DisplayName("Deve refletir isEnabled() como false para usuário desativado")
    void deveRefletirUsuarioDesativado() {
        Usuario usuario = new Usuario();
        usuario.setNome("Inativo");
        usuario.setEmail("inativo@lumina.com");
        usuario.setSenha("hash");
        usuario.setPerfil(new Perfil(3, "Recepcionista"));
        usuario.setAtivo(false);
        usuario.setPrimeiroAcesso(false);

        when(usuarioRepository.findByEmailIgnoreCase("inativo@lumina.com")).thenReturn(Optional.of(usuario));

        UserDetails details = service.loadUserByUsername("inativo@lumina.com");
        assertFalse(details.isEnabled());
    }

    @Test
    @DisplayName("Deve lançar UsernameNotFoundException quando o usuário não existir")
    void deveLancarExcecaoQuandoUsuarioNaoExistir() {
        when(usuarioRepository.findByEmailIgnoreCase("x@x.com")).thenReturn(Optional.empty());

        UsernameNotFoundException ex = assertThrows(UsernameNotFoundException.class,
                () -> service.loadUserByUsername("x@x.com"));
        assertTrue(ex.getMessage().contains("x@x.com"));
    }
}
