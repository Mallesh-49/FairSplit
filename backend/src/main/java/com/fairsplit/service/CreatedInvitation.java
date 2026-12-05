package com.fairsplit.service;

import java.time.LocalDateTime;

public record CreatedInvitation(
        Long id,
        Long groupId,
        String invitedEmail,
        String token,
        LocalDateTime expiresAt,
        String invitationUrl,
        boolean emailSent
) {
}
