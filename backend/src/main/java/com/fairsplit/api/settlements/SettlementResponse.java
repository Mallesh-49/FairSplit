package com.fairsplit.api.settlements;

import com.fairsplit.domain.Settlement;
import com.fairsplit.domain.enums.SettlementStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record SettlementResponse(
        Long id,
        Long groupId,
        Long fromUserId,
        Long toUserId,
        Long recordedByUserId,
        BigDecimal amount,
        String currency,
        SettlementStatus status,
        String note,
        LocalDateTime settledAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static SettlementResponse from(Settlement settlement) {
        return new SettlementResponse(
                settlement.getId(),
                settlement.getGroupId(),
                settlement.getFromUserId(),
                settlement.getToUserId(),
                settlement.getRecordedByUserId(),
                settlement.getAmount(),
                settlement.getCurrency(),
                settlement.getStatus(),
                settlement.getNote(),
                settlement.getSettledAt(),
                settlement.getCreatedAt(),
                settlement.getUpdatedAt()
        );
    }
}
