package com.fairsplit.repository;

import com.fairsplit.domain.Invitation;
import com.fairsplit.domain.enums.InvitationStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface InvitationRepository extends JpaRepository<Invitation, Long> {

    Optional<Invitation> findByTokenHash(byte[] tokenHash);

    List<Invitation> findAllByGroupIdAndStatusAndExpiresAtAfter(
            Long groupId,
            InvitationStatus status,
            LocalDateTime now
    );
}
