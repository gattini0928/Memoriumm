package com.memoriumm.services;

import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.ContentType;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.test.util.ReflectionTestUtils;

import org.thymeleaf.context.IContext;
import org.thymeleaf.spring6.SpringTemplateEngine;

import java.util.Map;
import java.util.Properties;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class EmailServiceTest {

    @Mock
    private JavaMailSender mailSender;

    @Mock
    private SpringTemplateEngine templateEngine;

    @InjectMocks
    private EmailService service;

    private static final String FROM = "memoriumm@example.com";
    private static final String TO = "gabriel@example.com";
    private static final String NAME = "Gabriel";

    private static final String HTML =
            "<html><body><h1>Memoriumm 🌻</h1></body></html>";

    @BeforeEach
    void setUp() {

        ReflectionTestUtils.setField(
                service,
                "from",
                FROM
        );
    }

    private MimeMessage createMessage() {

        return new MimeMessage(
                Session.getInstance(new Properties())
        );
    }

    private MimeMessage prepareMessage() {

        MimeMessage message = createMessage();

        when(mailSender.createMimeMessage())
                .thenReturn(message);

        return message;
    }

    private void assertEmail(
            MimeMessage message,
            String subject,
            String html
    ) throws Exception {

        message.saveChanges();

        assertThat(message.getFrom())
                .containsExactly(new InternetAddress(FROM));

        assertThat(
                message.getRecipients(Message.RecipientType.TO)
        ).containsExactly(new InternetAddress(TO));

        assertThat(message.getSubject())
                .isEqualTo(subject);

        assertThat(message.getContent())
                .isEqualTo(html);

        assertThat(message.isMimeType("text/html"))
                .isTrue();

        ContentType contentType =
                new ContentType(message.getContentType());

        assertThat(contentType.getParameter("charset"))
                .isEqualToIgnoringCase("UTF-8");

        verify(mailSender).send(message);
    }

    private void assertTemplateEmail(
            String template,
            String subject,
            Map<String, Object> variables,
            Runnable action
    ) throws Exception {

        MimeMessage message = prepareMessage();

        when(templateEngine.process(
                eq("emails/" + template),
                any(IContext.class)
        )).thenReturn(HTML);

        action.run();

        ArgumentCaptor<IContext> captor =
                ArgumentCaptor.forClass(IContext.class);

        verify(templateEngine).process(
                eq("emails/" + template),
                captor.capture()
        );

        IContext context = captor.getValue();

        assertThat(context.getVariableNames())
                .containsExactlyInAnyOrderElementsOf(
                        variables.keySet()
                );

        variables.forEach((key, value) -> {

            assertThat(context.getVariable(key))
                    .isEqualTo(value);
        });

        assertEmail(message, subject, HTML);
    }

    @Test
    void shouldSendHtmlEmail() throws Exception {

        MimeMessage message = prepareMessage();

        String subject = "Bem-vindo ao Memoriumm";

        service.sendEmail(
                TO,
                subject,
                HTML
        );

        assertEmail(message, subject, HTML);

        verifyNoInteractions(templateEngine);
    }

    @Test
    void shouldSendVerificationEmail() throws Exception {

        String actionUrl =
                "https://memoriumm.example/verify-email?token=abc";

        assertTemplateEmail(
                "verify-email",
                "Confirme seu e-mail | Memoriumm",
                Map.of(
                        "name", NAME,
                        "actionUrl", actionUrl,
                        "expirationText", "24 horas"
                ),
                () -> service.sendVerificationEmail(
                        TO,
                        NAME,
                        actionUrl
                )
        );
    }

    @Test
    void shouldSendPasswordResetEmail() throws Exception {

        String actionUrl =
                "https://memoriumm.example/reset-password?token=abc";

        assertTemplateEmail(
                "reset-password",
                "Recupere sua senha | Memoriumm",
                Map.of(
                        "name", NAME,
                        "actionUrl", actionUrl,
                        "expirationText", "15 minutos"
                ),
                () -> service.sendPasswordResetEmail(
                        TO,
                        NAME,
                        actionUrl
                )
        );
    }

    @Test
    void shouldSendPasswordChangedEmail() throws Exception {

        assertTemplateEmail(
                "password-changed",
                "Sua senha foi alterada | Memoriumm",
                Map.of(
                        "name", NAME
                ),
                () -> service.sendPasswordChangedEmail(
                        TO,
                        NAME
                )
        );
    }

    @Test
    void shouldSendAccountDeletionEmail() throws Exception {

        String actionUrl =
                "https://memoriumm.example/delete-account?token=abc";

        assertTemplateEmail(
                "delete-account",
                "Confirme a exclusão da sua conta | Memoriumm",
                Map.of(
                        "name", NAME,
                        "actionUrl", actionUrl,
                        "expirationText", "15 minutos"
                ),
                () -> service.sendAccountDeletionEmail(
                        TO,
                        NAME,
                        actionUrl
                )
        );
    }

    @Test
    void shouldSendAccountDeletedEmail() throws Exception {

        assertTemplateEmail(
                "account-deleted",
                "Até logo | Memoriumm",
                Map.of(
                        "name", NAME
                ),
                () -> service.sendAccountDeletedEmail(
                        TO,
                        NAME
                )
        );
    }

    @Test
    void shouldThrowWhenEmailPreparationFails() throws Exception {

        MimeMessage message = spy(createMessage());

        when(mailSender.createMimeMessage())
                .thenReturn(message);

        doThrow(new MessagingException("Erro no assunto"))
                .when(message)
                .setSubject("Teste", "UTF-8");

        assertThatThrownBy(() ->
                service.sendEmail(
                        TO,
                        "Teste",
                        HTML
                )
        )
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Erro ao preparar e-mail")
                .hasCauseInstanceOf(MessagingException.class);

        verify(mailSender, never())
                .send(any(MimeMessage.class));
    }

    @Test
    void shouldPropagateMailSenderFailure() {

        MimeMessage message = prepareMessage();

        doThrow(new MailSendException("Falha no SMTP"))
                .when(mailSender)
                .send(message);

        assertThatThrownBy(() ->
                service.sendEmail(
                        TO,
                        "Teste",
                        HTML
                )
        )
                .isInstanceOf(MailSendException.class)
                .hasMessage("Falha no SMTP");

        verify(mailSender).send(message);
    }

    @Test
    void shouldNotSendEmailWhenTemplateProcessingFails() {

        when(templateEngine.process(
                eq("emails/verify-email"),
                any(IContext.class)
        )).thenThrow(
                new IllegalStateException("Erro no template")
        );

        assertThatThrownBy(() ->
                service.sendVerificationEmail(
                        TO,
                        NAME,
                        "https://memoriumm.example/verify-email?token=abc"
                )
        )
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Erro no template");

        verifyNoInteractions(mailSender);
    }
}