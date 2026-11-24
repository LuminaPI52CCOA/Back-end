package com.lumina.backend.service.email;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

@Slf4j
@Service
public class EmailService {

    private static final DateTimeFormatter EXPIRACAO_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final String TEMPLATE_ACESSO_INICIAL = "email-acesso-inicial";

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final JavaMailSender directMailSender;
    private final TemplateEngine templateEngine;
    private final String appPublicUrl;
    private final String mailFrom;
    private final boolean mailEnabled;
    private final long validadeHoras;
    private final String mailHost;

    @Autowired
    public EmailService(ObjectProvider<JavaMailSender> mailSenderProvider,
                        TemplateEngine templateEngine,
                        @Value("${app.public-url:${APP_FRONT_URL:http://localhost:5173}}") String appPublicUrl,
                        @Value("${lumina.mail.from:no-reply@lumina.com}") String mailFrom,
                        @Value("${lumina.mail.enabled:true}") boolean mailEnabled,
                        @Value("${lumina.seguranca.senha-temporaria-validade-horas:72}") long validadeHoras,
                        @Value("${spring.mail.host:}") String mailHost) {
        this.mailSenderProvider = mailSenderProvider;
        this.directMailSender = null;
        this.templateEngine = templateEngine;
        this.appPublicUrl = limparBarraFinal(appPublicUrl);
        this.mailFrom = mailFrom;
        this.mailEnabled = mailEnabled;
        this.validadeHoras = validadeHoras;
        this.mailHost = mailHost;
    }

    public EmailService(JavaMailSender mailSender,
                        TemplateEngine templateEngine,
                        String appPublicUrl,
                        String mailFrom,
                        boolean mailEnabled,
                        long validadeHoras) {
        this.mailSenderProvider = null;
        this.directMailSender = mailSender;
        this.templateEngine = templateEngine;
        this.appPublicUrl = limparBarraFinal(appPublicUrl);
        this.mailFrom = mailFrom;
        this.mailEnabled = mailEnabled;
        this.validadeHoras = validadeHoras;
        this.mailHost = "configured";
    }

    public boolean enviarAcessoProvisorio(String destinatario, String nome, String senhaProvisoria, LocalDateTime expiraEm) {
        if (!mailEnabled) {
            log.info("Envio de e-mail desabilitado (lumina.mail.enabled=false). Destinatario: [{}]", destinatario);
            return false;
        }

        JavaMailSender mailSender = resolverMailSender();
        if (mailSender == null || mailHost == null || mailHost.isBlank()) {
            log.warn("Servidor SMTP nao configurado para envio de acesso provisorio. Destinatario: [{}]", destinatario);
            return false;
        }

        try {
            Context context = new Context(Locale.of("pt", "BR"));
            context.setVariable("nome", nome);
            context.setVariable("email", destinatario);
            context.setVariable("senhaProvisoria", senhaProvisoria);
            context.setVariable("loginUrl", appPublicUrl + "/login");
            context.setVariable("validadeHoras", validadeHoras);
            context.setVariable("expiraEmFormatado", expiraEm != null ? expiraEm.format(EXPIRACAO_FORMATTER) : "");

            String corpoHtml = templateEngine.process(TEMPLATE_ACESSO_INICIAL, context);

            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, true, StandardCharsets.UTF_8.name());
            helper.setFrom(mailFrom);
            helper.setTo(destinatario);
            helper.setSubject("Lumina — Dados de acesso provisório");
            helper.setText(corpoHtml, true);

            mailSender.send(mimeMessage);
            log.info("E-mail de acesso provisorio enviado com sucesso para [{}]", destinatario);
            return true;
        } catch (MessagingException | RuntimeException ex) {
            log.warn("Falha ao enviar e-mail de acesso provisorio para [{}]: {}", destinatario, ex.getMessage());
            return false;
        }
    }

    private JavaMailSender resolverMailSender() {
        if (directMailSender != null) {
            return directMailSender;
        }
        return mailSenderProvider != null ? mailSenderProvider.getIfAvailable() : null;
    }

    private static String limparBarraFinal(String url) {
        if (url == null || url.isBlank()) {
            return "http://localhost:5173";
        }
        return url.replaceAll("/+$", "");
    }
}
