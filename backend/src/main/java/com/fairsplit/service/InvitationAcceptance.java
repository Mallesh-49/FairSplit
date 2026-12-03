package com.fairsplit.service;

import com.fairsplit.domain.enums.InvitationStatus;

import java.time.LocalDateTime;

public record InvitationAcceptance(
        Long invitationId,
        Long groupId,
        InvitationStatus status,
        LocalDateTime acceptedAt
) {
}
