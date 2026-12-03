package com.fairsplit.service;

import com.fairsplit.domain.enums.InvitationStatus;

import java.time.LocalDateTime;

public record InvitationSummary(
        Long id,
        Long groupId,
        String invitedEmail,
        InvitationStatus status,
        LocalDateTime expiresAt,
        LocalDateTime createdAt
) {
}
