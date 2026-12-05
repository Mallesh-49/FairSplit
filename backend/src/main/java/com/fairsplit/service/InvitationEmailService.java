package com.fairsplit.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.MailException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

@Service
public class InvitationEmailService {

    private final JavaMailSender mailSender;
    private final boolean enabled;
    private final String fromAddress;
    private final String smtpHost;

    public InvitationEmailService(
            JavaMailSender mailSender,
            @Value("${fairsplit.mail.enabled:false}") boolean enabled,
            @Value("${fairsplit.mail.from:}") String fromAddress,
            @Value("${spring.mail.host:}") String smtpHost
    ) {
        this.mailSender = mailSender;
        this.enabled = enabled;
        this.fromAddress = fromAddress;
        this.smtpHost = smtpHost;
    }

    public boolean sendInvitation(String recipient, String invitationUrl, LocalDateTime expiresAt) {
        if (recipient == null || !enabled) {
            return false;
        }
        if (smtpHost.isBlank()) {
            throw new InvitationDeliveryException(
                    "Invitation email is enabled, but FAIRSPLIT_SMTP_HOST is not configured."
            );
        }
        if (fromAddress.isBlank()) {
            throw new InvitationDeliveryException(
                    "Invitation email is enabled, but FAIRSPLIT_EMAIL_FROM is not configured."
            );
        }

        SimpleMailMessage message = new SimpleMailMessage();
        message.setFrom(fromAddress);
        message.setTo(recipient);
        message.setSubject("You're invited to join a FairSplit group");
        message.setText(
                "You've been invited to join a group on FairSplit.\n\n"
                        + "Sign in or create an account with this email address, then open the link below:\n"
                        + invitationUrl
                        + "\n\nThis invitation expires at "
                        + expiresAt
                        + "."
        );
        try {
            mailSender.send(message);
        } catch (MailException exception) {
            throw new InvitationDeliveryException(
                    "The invitation was not sent. Check the SMTP configuration and try again.",
                    exception
            );
        }
        return true;
    }
}
