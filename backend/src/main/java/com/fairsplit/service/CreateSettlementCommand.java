package com.fairsplit.service;

import java.math.BigDecimal;

public record CreateSettlementCommand(
        Long groupId,
        Long fromUserId,
        Long toUserId,
        BigDecimal amount,
        String currency,
        String note
) {
}
