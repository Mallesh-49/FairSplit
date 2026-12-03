package com.fairsplit.repository;

import com.fairsplit.domain.Settlement;
import com.fairsplit.domain.enums.SettlementStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SettlementRepository extends JpaRepository<Settlement, Long> {

    List<Settlement> findAllByGroupIdOrderByCreatedAtDesc(Long groupId);

    List<Settlement> findAllByGroupIdAndStatusOrderByCreatedAtDesc(
            Long groupId,
            SettlementStatus status
    );
}
