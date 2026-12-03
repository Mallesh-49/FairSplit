package com.fairsplit.service;

import java.math.BigDecimal;

public record ExpenseParticipantInput(
        Long userId,
        BigDecimal shareAmount,
        BigDecimal sharePercentage
) {
}
