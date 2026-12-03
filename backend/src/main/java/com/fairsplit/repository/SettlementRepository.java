package com.fairsplit.repository;

import com.fairsplit.domain.Settlement;
import com.fairsplit.domain.enums.SettlementStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SettlementRepository extends JpaRepository<Settlement, Long> {

    List<Settlement> findAllByGroupIdOrderByCreatedAtDesc(Long groupId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select settlement from Settlement settlement "
            + "where settlement.id = :settlementId and settlement.groupId = :groupId")
    Optional<Settlement> findByIdAndGroupIdForUpdate(
            @Param("settlementId") Long settlementId,
            @Param("groupId") Long groupId
    );

    List<Settlement> findAllByGroupIdAndStatusOrderByCreatedAtDesc(
            Long groupId,
            SettlementStatus status
    );
}
