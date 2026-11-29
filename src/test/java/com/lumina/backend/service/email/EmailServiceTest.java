package com.lumina.backend.service.email;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.thymeleaf.spring6.SpringTemplateEngine;
import org.thymeleaf.templateresolver.ClassLoaderTemplateResolver;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("Testes unitários EmailService")
class EmailServiceTest {

    @Mock
    private JavaMailSender mailSender;

    private SpringTemplateEngine templateEngine;
    private ListAppender<ILoggingEvent> logAppender;
    private Logger logger;

    @BeforeEach
    void setUp() {
        ClassLoaderTemplateResolver resolver = new ClassLoaderTemplateResolver();
        resolver.setPrefix("templates/");
        resolver.setSuffix(".html");
        resolver.setTemplateMode("HTML");
        resolver.setCharacterEncoding(StandardCharsets.UTF_8.name());

        templateEngine = new SpringTemplateEngine();
        templateEngine.setTemplateResolver(resolver);

        logger = (Logger) LoggerFactory.getLogger(EmailService.class);
        logAppender = new ListAppender<>();
        logAppender.start();
        logger.addAppender(logAppender);
    }

    @AfterEach
    void tearDown() {
        logger.detachAppender(logAppender);
    }

    @Test
    @DisplayName("Deve renderizar template HTML, enviar e-mail e não expor senha nos logs")
    void deveEnviarEmailSemExporSenhaNosLogs() throws Exception {
        MimeMessage mimeMessage = new MimeMessage((Session) null);
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage);

        EmailService service = new EmailService(
                mailSender, templateEngine, "http://localhost:5173/", "no-reply@lumina.com", true, 72);

        String senhaProvisoria = "Tmp#9876AbCd";
        boolean enviado = service.enviarAcessoProvisorio(
                "novo@lumina.com",
                "Dra. Marina",
                senhaProvisoria,
                LocalDateTime.of(2026, 11, 25, 17, 0)
        );

        assertTrue(enviado);
        verify(mailSender, times(1)).send(mimeMessage);
        assertEquals("novo@lumina.com", mimeMessage.getAllRecipients()[0].toString());
        assertTrue(mimeMessage.getSubject().contains("Lumina"));

        String conteudo = extrairTextoMime(mimeMessage);
        assertTrue(conteudo.contains("Dra. Marina"));
        assertTrue(conteudo.contains("novo@lumina.com"));
        assertTrue(conteudo.contains(senhaProvisoria));
        assertTrue(conteudo.contains("http://localhost:5173/login"));
        assertTrue(conteudo.contains("72"));

        assertNenhumaSenhaNosLogs(senhaProvisoria);
    }

    @Test
    @DisplayName("Deve retornar false em falha de SMTP sem lançar exceção e sem vazar senha nos logs")
    void deveTratarFalhaDeEnvioSemExporSenha() {
        MimeMessage mimeMessage = new MimeMessage((Session) null);
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage);
        doThrow(new MailSendException("SMTP indisponivel")).when(mailSender).send(any(MimeMessage.class));

        EmailService service = new EmailService(
                mailSender, templateEngine, "http://localhost:5173", "no-reply@lumina.com", true, 72);

        String senhaProvisoria = "Segredo#1234";
        boolean enviado = service.enviarAcessoProvisorio(
                "falha@lumina.com",
                "Dr. Lucas",
                senhaProvisoria,
                LocalDateTime.of(2026, 11, 25, 17, 0)
        );

        assertFalse(enviado);
        assertNenhumaSenhaNosLogs(senhaProvisoria);
    }

    @Test
    @DisplayName("Não deve chamar JavaMailSender quando envio estiver desabilitado")
    void naoDeveEnviarQuandoDesabilitado() {
        EmailService service = new EmailService(
                mailSender, templateEngine, "http://localhost:5173", "no-reply@lumina.com", false, 72);

        boolean enviado = service.enviarAcessoProvisorio(
                "off@lumina.com", "Teste", "Tmp@123456", LocalDateTime.now().plusHours(72));

        assertFalse(enviado);
        verifyNoInteractions(mailSender);
    }

    @Test
    @DisplayName("Não deve tentar conectar ao Gmail quando credenciais estiverem em branco")
    void naoDeveEnviarViaGmailSemCredenciais() {
        EmailService service = new EmailService(
                mailSender, templateEngine, "http://localhost:5173", "", true, 72,
                "smtp.gmail.com", "", "");

        boolean enviado = service.enviarAcessoProvisorio(
                "destino@lumina.com", "Teste", "Tmp@123456", LocalDateTime.now().plusHours(72));

        assertFalse(enviado);
        verifyNoInteractions(mailSender);
    }

    @Test
    @DisplayName("Deve usar mailUsername como remetente no Gmail quando mailFrom estiver vazio ou padrão")
    void deveUsarUsernameComoRemetenteNoGmailQuandoFromPadraoOuVazio() throws Exception {
        MimeMessage mimeMessage = new MimeMessage((Session) null);
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage);

        EmailService service = new EmailService(
                mailSender, templateEngine, "http://localhost:5173", "no-reply@lumina.com", true, 72,
                "smtp.gmail.com", "clinica@gmail.com", "app-password");

        boolean enviado = service.enviarAcessoProvisorio(
                "destino@lumina.com", "Dra. Marina", "Tmp#9876AbCd", LocalDateTime.of(2026, 11, 25, 17, 0));

        assertTrue(enviado);
        verify(mailSender, times(1)).send(mimeMessage);
        assertEquals("clinica@gmail.com", mimeMessage.getFrom()[0].toString());
    }

    @Test
    @DisplayName("Deve preservar mailFrom explícito mesmo usando Gmail")
    void devePreservarFromExplicitoNoGmail() throws Exception {
        MimeMessage mimeMessage = new MimeMessage((Session) null);
        when(mailSender.createMimeMessage()).thenReturn(mimeMessage);

        EmailService service = new EmailService(
                mailSender, templateEngine, "http://localhost:5173", "contato@clinica.com", true, 72,
                "smtp.gmail.com", "clinica@gmail.com", "app-password");

        boolean enviado = service.enviarAcessoProvisorio(
                "destino@lumina.com", "Dra. Marina", "Tmp#9876AbCd", LocalDateTime.of(2026, 11, 25, 17, 0));

        assertTrue(enviado);
        assertEquals("contato@clinica.com", mimeMessage.getFrom()[0].toString());
    }

    private void assertNenhumaSenhaNosLogs(String senha) {
        for (ILoggingEvent evento : logAppender.list) {
            assertFalse(evento.getFormattedMessage().contains(senha),
                    "Senha provisória não pode aparecer nos logs");
        }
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
