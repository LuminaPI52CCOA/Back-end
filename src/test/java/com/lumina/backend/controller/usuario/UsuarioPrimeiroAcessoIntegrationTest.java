package com.lumina.backend.controller.usuario;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lumina.backend.controller.UsuarioController;
import com.lumina.backend.model.Cliente;
import com.lumina.backend.model.Consulta;
import com.lumina.backend.model.Especialidade;
import com.lumina.backend.model.Perfil;
import com.lumina.backend.model.Usuario;
import com.lumina.backend.repository.ClienteRepository;
import com.lumina.backend.repository.ConsultaRepository;
import com.lumina.backend.repository.EspecialidadeRepository;
import com.lumina.backend.repository.PerfilRepository;
import com.lumina.backend.repository.UsuarioRepository;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.util.HtmlUtils;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "lumina.mail.enabled=true",
        "spring.mail.host=smtp.teste.local"
})
@AutoConfigureMockMvc
@Import(UsuarioPrimeiroAcessoIntegrationTest.ConfigRelogioTeste.class)
@DisplayName("Integração do cadastro sem senha, primeiro acesso, desativação e reenvio")
class UsuarioPrimeiroAcessoIntegrationTest {

    private static final ZoneId ZONA = ZoneId.of("America/Sao_Paulo");
    private static final Instant INSTANTE_INICIAL =
            ZonedDateTime.of(2026, 11, 22, 10, 0, 0, 0, ZONA).toInstant();
    private static final Pattern PADRAO_SENHA_HTML = Pattern.compile("<code[^>]*>([^<]+)</code>");

    @TestConfiguration
    static class ConfigRelogioTeste {
        @Bean
        @Primary
        RelogioControlavel relogioControlavel() {
            return new RelogioControlavel(INSTANTE_INICIAL, ZONA);
        }
    }

    static class RelogioControlavel extends Clock {
        private Instant agora;
        private final ZoneId zone;

        RelogioControlavel(Instant agora, ZoneId zone) {
            this.agora = agora;
            this.zone = zone;
        }

        void resetar() {
            this.agora = INSTANTE_INICIAL;
        }

        void avancarHoras(long horas) {
            this.agora = this.agora.plus(Duration.ofHours(horas));
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return new RelogioControlavel(agora, zone);
        }

        @Override
        public Instant instant() {
            return agora;
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UsuarioRepository usuarioRepository;

    @Autowired
    private PerfilRepository perfilRepository;

    @Autowired
    private ConsultaRepository consultaRepository;

    @Autowired
    private ClienteRepository clienteRepository;

    @Autowired
    private EspecialidadeRepository especialidadeRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private RelogioControlavel relogio;

    @MockitoBean
    private JavaMailSenderImpl mailSender;

    private jakarta.servlet.http.Cookie cookieRecepcao;
    private Long idRecepcaoTeste;

    @BeforeEach
    void preparar() throws Exception {
        relogio.resetar();
        reset(mailSender);
        when(mailSender.createMimeMessage()).thenAnswer(inv -> new MimeMessage((Session) null));

        consultaRepository.deleteAll();

        limparUsuariosDeTeste();

        Perfil perfilRecepcao = perfilRepository.findAll().stream()
                .filter(p -> "Recepcionista".equalsIgnoreCase(p.getNome()))
                .findFirst()
                .orElseGet(() -> perfilRepository.save(new Perfil(null, "Recepcionista")));

        Usuario recepcao = usuarioRepository.findByEmailIgnoreCase("recepcao.integracao@lumina.com")
                .orElseGet(Usuario::new);
        recepcao.setNome("Recepcao Integracao");
        recepcao.setCpf("39053344705");
        recepcao.setEmail("recepcao.integracao@lumina.com");
        recepcao.setSenha(passwordEncoder.encode("Recepcao@123"));
        recepcao.setPerfil(perfilRecepcao);
        recepcao.setAtivo(true);
        recepcao.setPrimeiroAcesso(false);
        recepcao.setSenhaTemporariaExpiraEm(null);
        recepcao.setDataDesativacao(null);
        idRecepcaoTeste = usuarioRepository.save(recepcao).getIdUsuario();

        cookieRecepcao = autenticarEExtrairCookie("recepcao.integracao@lumina.com", "Recepcao@123", false);
    }

    @AfterEach
    void limpar() {
        consultaRepository.deleteAll();
        limparUsuariosDeTeste();
    }

    private void limparUsuariosDeTeste() {
        for (String email : new String[]{
                "novo.dentista@lumina.com",
                "expira.teste@lumina.com",
                "recepcao.integracao@lumina.com"
        }) {
            usuarioRepository.findByEmailIgnoreCase(email).ifPresent(usuarioRepository::delete);
        }
    }

    @Test
    @DisplayName("Fluxo completo: cadastro sem senha, primeiro acesso bloqueado até troca, desativação, reativação e expiração/reenvio")
    void deveExecutarFluxoCompletoDeCadastroEPrimeiroAcesso() throws Exception {
        // 1. POST /usuarios sem autenticacao deve retornar 401
        mockMvc.perform(post("/usuarios")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "nome", "Sem Auth",
                                "cpf", "52998224725",
                                "email", "novo.dentista@lumina.com",
                                "fkPerfil", 2,
                                "cro", "SP-99999"
                        ))))
                .andExpect(status().isUnauthorized());

        // 2. Recepcionista cadastra novo dentista sem informar senha
        // Primeiro valida obrigatoriedade de CRO para dentista
        mockMvc.perform(post("/usuarios")
                        .cookie(cookieRecepcao)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "nome", "Dentista Sem CRO",
                                "cpf", "52998224725",
                                "email", "novo.dentista@lumina.com",
                                "fkPerfil", 2,
                                "cro", "N/A"
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.mensagem").value("CRO é obrigatório para dentistas"));

        MvcResult cadastroRes = mockMvc.perform(post("/usuarios")
                        .cookie(cookieRecepcao)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "nome", "Dr. Novo Dentista",
                                "cpf", "52998224725",
                                "email", "novo.dentista@lumina.com",
                                "fkPerfil", 2,
                                "cro", "SP-CD-88776"
                        ))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("novo.dentista@lumina.com"))
                .andExpect(jsonPath("$.cpfMascarado").value("***.982.247-**"))
                .andExpect(jsonPath("$.ativo").value(true))
                .andExpect(jsonPath("$.primeiroAcesso").value(true))
                .andExpect(jsonPath("$.emailEnviado").value(true))
                .andReturn();

        JsonNode cadastroJson = objectMapper.readTree(cadastroRes.getResponse().getContentAsString());
        assertFalse(cadastroJson.has("senha"), "Resposta não pode conter campo senha");
        long idNovoDentista = cadastroJson.get("idUsuario").asLong();

        // Captura a senha provisoria enviada no HTML do e-mail
        ArgumentCaptor<MimeMessage> mailCaptor = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender, times(1)).send(mailCaptor.capture());
        String senhaProvisoria = extrairSenhaDoEmail(mailCaptor.getValue());

        // 3. Novo dentista faz login com senha provisoria -> primeiroAcesso=true
        jakarta.servlet.http.Cookie cookieDentista = autenticarEExtrairCookie(
                "novo.dentista@lumina.com", senhaProvisoria, true);

        // 4. Enquanto primeiroAcesso=true, rotas internas retornam 403 PRIMEIRO_ACESSO_PENDENTE
        mockMvc.perform(get("/clientes").cookie(cookieDentista))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("PRIMEIRO_ACESSO_PENDENTE"));

        // 5. Repetir a senha provisoria deve retornar 400
        mockMvc.perform(post("/usuarios/primeiro-acesso/senha")
                        .cookie(cookieDentista)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "senhaAtual", senhaProvisoria,
                                "novaSenha", senhaProvisoria,
                                "confirmacaoSenha", senhaProvisoria
                        ))))
                .andExpect(status().isBadRequest());

        // 6. Redefinir para nova senha valida libera o acesso imediatamente
        mockMvc.perform(post("/usuarios/primeiro-acesso/senha")
                        .cookie(cookieDentista)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "senhaAtual", senhaProvisoria,
                                "novaSenha", "Definitiva@2026",
                                "confirmacaoSenha", "Definitiva@2026"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.primeiroAcesso").value(false));

        mockMvc.perform(get("/usuarios/" + idNovoDentista).cookie(cookieDentista))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.primeiroAcesso").value(false));

        // 7. Auto-desativacao e bloqueada (400)
        mockMvc.perform(patch("/usuarios/" + idRecepcaoTeste + "/desativar").cookie(cookieRecepcao))
                .andExpect(status().isBadRequest());

        // 8. Preview de desativacao conta consultas futuras ativas do dentista
        criarConsultaFuturaParaDentista(idNovoDentista);
        mockMvc.perform(get("/usuarios/" + idNovoDentista + "/desativacao-preview").cookie(cookieRecepcao))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.consultasFuturas").value(1));

        // 9. Desativacao invalida sessao existente imediatamente e bloqueia novo login
        mockMvc.perform(patch("/usuarios/" + idNovoDentista + "/desativar").cookie(cookieRecepcao))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/usuarios/" + idNovoDentista).cookie(cookieDentista))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/usuarios/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "novo.dentista@lumina.com",
                                "senha", "Definitiva@2026"
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("USUARIO_DESATIVADO"));

        // 10. Reativacao restaura o login
        mockMvc.perform(patch("/usuarios/" + idNovoDentista + "/reativar").cookie(cookieRecepcao))
                .andExpect(status().isNoContent());
        autenticarEExtrairCookie("novo.dentista@lumina.com", "Definitiva@2026", false);

        // 11. Expiracao apos 72h + reenvio invalida senha anterior
        reset(mailSender);
        when(mailSender.createMimeMessage()).thenAnswer(inv -> new MimeMessage((Session) null));
        MvcResult cadExpRes = mockMvc.perform(post("/usuarios")
                        .cookie(cookieRecepcao)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "nome", "Recepcao Expiracao",
                                "cpf", "11144477735",
                                "email", "expira.teste@lumina.com",
                                "fkPerfil", 3
                        ))))
                .andExpect(status().isCreated())
                .andReturn();
        long idExpiracao = objectMapper.readTree(cadExpRes.getResponse().getContentAsString()).get("idUsuario").asLong();

        ArgumentCaptor<MimeMessage> capExp1 = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender, times(1)).send(capExp1.capture());
        String primeiraSenhaTmp = extrairSenhaDoEmail(capExp1.getValue());

        relogio.avancarHoras(73);

        mockMvc.perform(post("/usuarios/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "expira.teste@lumina.com",
                                "senha", primeiraSenhaTmp
                        ))))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.codigo").value("SENHA_PROVISORIA_EXPIRADA"));

        reset(mailSender);
        when(mailSender.createMimeMessage()).thenAnswer(inv -> new MimeMessage((Session) null));
        mockMvc.perform(post("/usuarios/" + idExpiracao + "/reenviar-acesso").cookie(cookieRecepcao))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.emailEnviado").value(true));

        ArgumentCaptor<MimeMessage> capExp2 = ArgumentCaptor.forClass(MimeMessage.class);
        verify(mailSender, times(1)).send(capExp2.capture());
        String segundaSenhaTmp = extrairSenhaDoEmail(capExp2.getValue());
        assertNotEquals(primeiraSenhaTmp, segundaSenhaTmp);

        // Senha provisoria anterior foi invalidada imediatamente
        mockMvc.perform(post("/usuarios/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", "expira.teste@lumina.com",
                                "senha", primeiraSenhaTmp
                        ))))
                .andExpect(status().isUnauthorized());

        // Nova senha provisoria funciona
        autenticarEExtrairCookie("expira.teste@lumina.com", segundaSenhaTmp, true);

        // 12. Listagem paginada com filtros por termo (nome, email, CPF), perfil e ativo
        mockMvc.perform(get("/usuarios")
                        .cookie(cookieRecepcao)
                        .param("fkPerfil", "2")
                        .param("ativo", "true")
                        .param("termo", "529.982"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].email").value("novo.dentista@lumina.com"))
                .andExpect(jsonPath("$.content[0].cpfMascarado").value("***.982.247-**"))
                .andExpect(jsonPath("$.content[0].senha").doesNotExist());

        // 13. PUT atualiza dados sem alterar senha/status e bloqueia dentista editando terceiro
        mockMvc.perform(put("/usuarios/" + idNovoDentista)
                        .cookie(cookieRecepcao)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "nome", "Dr. Novo Dentista Editado"
                        ))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nome").value("Dr. Novo Dentista Editado"))
                .andExpect(jsonPath("$.ativo").value(true));

        jakarta.servlet.http.Cookie cookieDentistaAtual = autenticarEExtrairCookie(
                "novo.dentista@lumina.com", "Definitiva@2026", false);
        mockMvc.perform(put("/usuarios/" + idRecepcaoTeste)
                        .cookie(cookieDentistaAtual)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("nome", "Tentativa Indevida"))))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("Contrato OpenAPI (/v3/api-docs) deve refletir novos endpoints e DTOs sem campo senha")
    void deveValidarContratoSwaggerOpenApi() throws Exception {
        MvcResult apiDocs = mockMvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode root = objectMapper.readTree(apiDocs.getResponse().getContentAsString());
        JsonNode paths = root.get("paths");
        assertTrue(paths.has("/usuarios/primeiro-acesso/senha"));
        assertTrue(paths.has("/usuarios/{id}/desativar"));
        assertTrue(paths.has("/usuarios/{id}/reativar"));
        assertTrue(paths.has("/usuarios/{id}/reenviar-acesso"));
        assertTrue(paths.has("/usuarios/{id}/desativacao-preview"));

        JsonNode schemas = root.path("components").path("schemas");
        assertFalse(schemas.path("UsuarioResponse").path("properties").has("senha"));
        assertFalse(schemas.path("UsuarioCadastroRequest").path("properties").has("senha"));
        assertFalse(schemas.path("UsuarioCadastroRequest").path("properties").has("ativo"));
        assertFalse(schemas.path("UsuarioAtualizacaoRequest").path("properties").has("senha"));
        assertFalse(schemas.path("UsuarioAtualizacaoRequest").path("properties").has("ativo"));
        assertTrue(schemas.path("UsuarioSessaoDto").path("properties").has("primeiroAcesso"));
        assertTrue(schemas.path("UsuarioAcessoResponse").path("properties").has("emailEnviado"));
    }

    private jakarta.servlet.http.Cookie autenticarEExtrairCookie(String email, String senha, boolean esperadoPrimeiroAcesso) throws Exception {
        MvcResult result = mockMvc.perform(post("/usuarios/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("email", email, "senha", senha))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.primeiroAcesso").value(esperadoPrimeiroAcesso))
                .andReturn();

        jakarta.servlet.http.Cookie cookie = result.getResponse().getCookie(UsuarioController.COOKIE_NOME);
        assertNotNull(cookie, "Cookie authToken deveria ser retornado no login");
        return cookie;
    }

    private void criarConsultaFuturaParaDentista(Long idDentista) {
        Usuario dentista = usuarioRepository.findById(idDentista).orElseThrow();
        Cliente cliente = clienteRepository.findAll().stream().findFirst().orElseGet(() -> {
            Cliente c = new Cliente();
            c.setNome("Paciente Preview");
            c.setCpf("90090090099");
            c.setDataNascimento(LocalDate.of(1990, 1, 1));
            c.setNumeroCelular("11999990000");
            return clienteRepository.save(c);
        });
        Especialidade esp = especialidadeRepository.findAll().stream().findFirst()
                .orElseGet(() -> especialidadeRepository.save(new Especialidade(null, "Clínica Geral")));

        Consulta c = new Consulta();
        c.setCliente(cliente);
        c.setUsuario(dentista);
        c.setEspecialidade(esp);
        c.setData(LocalDate.of(2026, 11, 25));
        c.setHorarioInicio(LocalTime.of(9, 0));
        c.setHorarioFim(LocalTime.of(9, 30));
        c.setStatus("AGENDADA");
        c.setPularOdontograma(true);
        consultaRepository.save(c);
    }

    private static String extrairSenhaDoEmail(MimeMessage message) throws Exception {
        String html = extrairTextoMime(message);
        Matcher matcher = PADRAO_SENHA_HTML.matcher(html);
        assertTrue(matcher.find(), "Template HTML do e-mail deveria conter a senha provisória em <code>");
        return HtmlUtils.htmlUnescape(matcher.group(1).trim());
    }

    private static String extrairTextoMime(MimeMessage message) throws Exception {
        Object content = message.getContent();
        if (content instanceof String str) {
            return str;
        }
        if (content instanceof jakarta.mail.Multipart multipart) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < multipart.getCount(); i++) {
                Object partContent = multipart.getBodyPart(i).getContent();
                if (partContent instanceof String s) {
                    sb.append(s);
                } else if (partContent instanceof jakarta.mail.Multipart sub) {
                    for (int j = 0; j < sub.getCount(); j++) {
                        sb.append(sub.getBodyPart(j).getContent());
                    }
                }
            }
            return sb.toString();
        }
        return String.valueOf(content);
    }
}
