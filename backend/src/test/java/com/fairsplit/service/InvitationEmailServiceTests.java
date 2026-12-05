package com.fairsplit.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class InvitationEmailServiceTests {

    @Mock
    private JavaMailSender mailSender;

    @Test
    void doesNotSendWhenEmailDeliveryIsDisabled() {
        InvitationEmailService emailService = new InvitationEmailService(
                mailSender, false, "noreply@example.com", ""
        );

        assertFalse(emailService.sendInvitation(
                "friend@example.com",
                "http://localhost:5173/#invite=token",
                LocalDateTime.now().plusDays(15)
        ));
        verifyNoInteractions(mailSender);
    }

    @Test
    void doesNotSendEmailForAnOpenInvitation() {
        InvitationEmailService emailService = new InvitationEmailService(
                mailSender, true, "noreply@example.com", "smtp.example.com"
        );

        assertFalse(emailService.sendInvitation(
                null,
                "http://localhost:5173/#invite=token",
                LocalDateTime.now().plusDays(15)
        ));
        verifyNoInteractions(mailSender);
    }

    @Test
    void sendsInviteLinkToTheEmailBoundToTheInvitation() {
        InvitationEmailService emailService = new InvitationEmailService(
                mailSender, true, "noreply@example.com", "smtp.example.com"
        );
        String invitationUrl = "https://fairsplit.example/#invite=secure-token";
        LocalDateTime expiresAt = LocalDateTime.of(2026, 12, 19, 10, 30);

        assertTrue(emailService.sendInvitation(
                "friend@example.com",
                invitationUrl,
                expiresAt
        ));

        ArgumentCaptor<SimpleMailMessage> messageCaptor =
                ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(mailSender).send(messageCaptor.capture());
        SimpleMailMessage message = messageCaptor.getValue();
        assertEquals("noreply@example.com", message.getFrom());
        assertEquals("friend@example.com", message.getTo()[0]);
        assertTrue(message.getText().contains(invitationUrl));
        assertTrue(message.getText().contains(expiresAt.toString()));
    }

    @Test
    void reportsMissingSmtpHostInsteadOfPretendingAnEmailWasSent() {
        InvitationEmailService emailService = new InvitationEmailService(
                mailSender, true, "noreply@example.com", ""
        );

        InvitationDeliveryException exception = assertThrows(
                InvitationDeliveryException.class,
                () -> emailService.sendInvitation(
                        "friend@example.com",
                        "http://localhost:5173/#invite=token",
                        LocalDateTime.now().plusDays(15)
                )
        );

        assertTrue(exception.getMessage().contains("FAIRSPLIT_SMTP_HOST"));
        verifyNoInteractions(mailSender);
    }

    @Test
    void surfacesSmtpSendFailures() {
        InvitationEmailService emailService = new InvitationEmailService(
                mailSender, true, "noreply@example.com", "smtp.example.com"
        );
        doThrow(new MailSendException("SMTP unavailable"))
                .when(mailSender)
                .send(any(SimpleMailMessage.class));

        InvitationDeliveryException exception = assertThrows(
                InvitationDeliveryException.class,
                () -> emailService.sendInvitation(
                        "friend@example.com",
                        "http://localhost:5173/#invite=token",
                        LocalDateTime.now().plusDays(15)
                )
        );

        assertTrue(exception.getMessage().contains("not sent"));
        assertTrue(exception.getCause() instanceof MailSendException);
    }
}
