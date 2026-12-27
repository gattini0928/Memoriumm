package com.memoriumm.services;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;

import java.util.Map;

@Service
public class EmailService {

    private final JavaMailSender mailSender;
    private final SpringTemplateEngine templateEngine;

    @Value("${app.mail.from}")
    private String from;

    public EmailService(JavaMailSender mailSender,
                        SpringTemplateEngine templateEngine) {
        this.mailSender = mailSender;
        this.templateEngine = templateEngine;
    }

    public void sendEmail(String to, String subject, String html) {
        MimeMessage message = mailSender.createMimeMessage();

        try {
            MimeMessageHelper helper = new MimeMessageHelper(
                    message, false, "UTF-8"
            );

            helper.setFrom(from);
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(html, true);

            mailSender.send(message);

        } catch (MessagingException e) {
            throw new IllegalStateException("Erro ao preparar e-mail", e);
        }
    }

    private void sendTemplateEmail(
            String to,
            String subject,
            String template,
            Map<String, Object> variables
    ) {
        Context context = new Context();
        context.setVariables(variables);

        String html = templateEngine.process(
                "emails/" + template, context
        );

        sendEmail(to, subject, html);
    }

    public void sendVerificationEmail(
            String to, String name, String actionUrl
    ) {
        sendTemplateEmail(
                to,
                "Confirme seu e-mail | Memoriumm",
                "verify-email",
                Map.of(
                        "name", name,
                        "actionUrl", actionUrl,
                        "expirationText", "24 horas"
                )
        );
    }

    public void sendPasswordResetEmail(
            String to, String name, String actionUrl
    ) {
        sendTemplateEmail(
                to,
                "Recupere sua senha | Memoriumm",
                "reset-password",
                Map.of(
                        "name", name,
                        "actionUrl", actionUrl,
                        "expirationText", "15 minutos"
                )
        );
    }

    public void sendPasswordChangedEmail(
            String to, String name
    ) {
        sendTemplateEmail(
                to,
                "Sua senha foi alterada | Memoriumm",
                "password-changed",
                Map.of("name", name)
        );
    }

    public void sendAccountDeletionEmail(
            String to, String name, String actionUrl
    ) {
        sendTemplateEmail(
                to,
                "Confirme a exclusão da sua conta | Memoriumm",
                "delete-account",
                Map.of(
                        "name", name,
                        "actionUrl", actionUrl,
                        "expirationText", "15 minutos"
                )
        );
    }

    public void sendAccountDeletedEmail(
            String to, String name
    ) {
        sendTemplateEmail(
                to,
                "Até logo | Memoriumm",
                "account-deleted",
                Map.of("name", name)
        );
    }
}