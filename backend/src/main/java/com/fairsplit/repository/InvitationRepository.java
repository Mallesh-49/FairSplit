package com.fairsplit.repository;

import com.fairsplit.domain.Invitation;
import com.fairsplit.domain.enums.InvitationStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface InvitationRepository extends JpaRepository<Invitation, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Invitation> findByTokenHash(byte[] tokenHash);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Invitation> findByIdAndGroupId(Long id, Long groupId);

    List<Invitation> findAllByGroupIdOrderByCreatedAtDesc(Long groupId);

    List<Invitation> findAllByGroupIdAndStatusAndExpiresAtAfter(
            Long groupId,
            InvitationStatus status,
            LocalDateTime now
    );
}
