package com.lumina.backend.service.consulta;

import com.lumina.backend.dto.cliente.ClienteRequest;
import com.lumina.backend.dto.usuario.UsuarioAtualizacaoRequest;
import com.lumina.backend.exception.EntidadeNaoEncontradaException;
import com.lumina.backend.model.Cliente;
import com.lumina.backend.model.Perfil;
import com.lumina.backend.model.Usuario;
import com.lumina.backend.repository.AnamneseRepository;
import com.lumina.backend.repository.ClienteRepository;
import com.lumina.backend.repository.ConsultaRepository;
import com.lumina.backend.repository.EstadoCivilRepository;
import com.lumina.backend.repository.PerfilRepository;
import com.lumina.backend.repository.UsuarioRepository;
import com.lumina.backend.security.GerenciadorTokenJwt;
import com.lumina.backend.service.cliente.ClienteService;
import com.lumina.backend.service.email.EmailService;
import com.lumina.backend.service.usuario.GeradorSenhaService;
import com.lumina.backend.service.usuario.UsuarioService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Cada consulta cacheada leva junto os dados do paciente e do dentista, entao editar um
 * deles tem de descartar a agenda inteira.
 */
@ExtendWith(MockitoExtension.class)
class AgendaCacheInvalidacaoCadastroTest {

    @Mock
    private AgendaCacheService agendaCache;
    @Mock
    private UsuarioRepository usuarioRepository;
    @Mock
    private PerfilRepository perfilRepository;
    @Mock
    private ConsultaRepository consultaRepository;
    @Mock
    private AuthenticationManager authenticationManager;
    @Mock
    private GerenciadorTokenJwt gerenciadorTokenJwt;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private GeradorSenhaService geradorSenhaService;
    @Mock
    private EmailService emailService;
    @Mock
    private ClienteRepository clienteRepository;
    @Mock
    private AnamneseRepository anamneseRepository;
    @Mock
    private EstadoCivilRepository estadoCivilRepository;

    private UsuarioService usuarioService() {
        UsuarioService service = new UsuarioService(
                usuarioRepository,
                perfilRepository,
                consultaRepository,
                authenticationManager,
                gerenciadorTokenJwt,
                passwordEncoder,
                geradorSenhaService,
                emailService,
                Clock.fixed(Instant.parse("2026-11-29T12:00:00Z"), ZoneId.of("America/Sao_Paulo")),
                72L
        );
        service.setAgendaCache(agendaCache);
        return service;
    }

    private static Usuario dentista() {
        return new Usuario(2L, "Dra. Ana", "98765432100", "ana@lumina.com", "hash",
                new Perfil(2, "Dentista"), "SP-1", true);
    }

    @Test
    @DisplayName("Atualizar usuario invalida a agenda inteira depois de salvar")
    void atualizarUsuarioInvalida() {
        when(usuarioRepository.findById(2L)).thenReturn(Optional.of(dentista()));
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));
        UsuarioAtualizacaoRequest request = UsuarioAtualizacaoRequest.builder()
                .nome("Dra. Ana Maria")
                .build();

        usuarioService().atualizar(request, 2L);

        InOrder ordem = inOrder(usuarioRepository, agendaCache);
        ordem.verify(usuarioRepository).save(any(Usuario.class));
        ordem.verify(agendaCache).invalidarTudo();
    }

    @Test
    @DisplayName("Desativar usuario invalida a agenda inteira depois de salvar")
    void desativarUsuarioInvalida() {
        when(usuarioRepository.findById(2L)).thenReturn(Optional.of(dentista()));
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));

        usuarioService().desativar(2L, "recepcao@lumina.com");

        InOrder ordem = inOrder(usuarioRepository, agendaCache);
        ordem.verify(usuarioRepository).save(any(Usuario.class));
        ordem.verify(agendaCache).invalidarTudo();
    }

    @Test
    @DisplayName("Reativar usuario invalida a agenda inteira depois de salvar")
    void reativarUsuarioInvalida() {
        Usuario inativo = dentista();
        inativo.setAtivo(false);
        when(usuarioRepository.findById(2L)).thenReturn(Optional.of(inativo));
        when(usuarioRepository.save(any(Usuario.class))).thenAnswer(inv -> inv.getArgument(0));

        usuarioService().reativar(2L);

        InOrder ordem = inOrder(usuarioRepository, agendaCache);
        ordem.verify(usuarioRepository).save(any(Usuario.class));
        ordem.verify(agendaCache).invalidarTudo();
    }

    @Test
    @DisplayName("Usuario inexistente nao invalida nada")
    void usuarioInexistenteNaoInvalida() {
        when(usuarioRepository.findById(9L)).thenReturn(Optional.empty());

        assertThrows(EntidadeNaoEncontradaException.class,
                () -> usuarioService().desativar(9L, "recepcao@lumina.com"));
        verifyNoInteractions(agendaCache);
    }

    @Test
    @DisplayName("Atualizar paciente invalida a agenda inteira depois de salvar")
    void atualizarPacienteInvalida() {
        Cliente existente = new Cliente();
        existente.setIdCliente(1L);
        existente.setNome("Carlos Silva");
        when(clienteRepository.findById(1L)).thenReturn(Optional.of(existente));
        when(clienteRepository.save(any(Cliente.class))).thenAnswer(inv -> inv.getArgument(0));
        ClienteService service = new ClienteService(clienteRepository, anamneseRepository, estadoCivilRepository);
        service.setAgendaCache(agendaCache);

        ClienteRequest request = ClienteRequest.builder()
                .nome("Carlos Souza")
                .cpf("111.111.111-11")
                .rg("RG-123")
                .dataNascimento(LocalDate.of(1998, 5, 21))
                .naturalidade("SP")
                .nacionalidade("Brasileira")
                .sexo('M')
                .cep("01010-000")
                .enderecoResidencial("Rua Flores")
                .email("carlos@email.com")
                .numeroCelular("(11) 91234-5678")
                .fkEstadoCivil(1)
                .build();

        service.atualizar(request, 1L);

        InOrder ordem = inOrder(clienteRepository, agendaCache);
        ordem.verify(clienteRepository).save(any(Cliente.class));
        ordem.verify(agendaCache).invalidarTudo();
    }
}
