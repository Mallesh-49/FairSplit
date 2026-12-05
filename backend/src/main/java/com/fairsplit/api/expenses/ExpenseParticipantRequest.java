package com.fairsplit.api.expenses;

import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record ExpenseParticipantRequest(
        @NotNull Long userId,
        BigDecimal shareAmount,
        BigDecimal sharePercentage
) {
}
