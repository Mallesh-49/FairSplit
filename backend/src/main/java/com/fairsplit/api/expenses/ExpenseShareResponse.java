package com.fairsplit.api.expenses;

import com.fairsplit.domain.ExpenseSplit;

import java.math.BigDecimal;

public record ExpenseShareResponse(
        Long userId,
        BigDecimal amount,
        BigDecimal percentage
) {
    public static ExpenseShareResponse from(ExpenseSplit split) {
        return new ExpenseShareResponse(
                split.getId().getUserId(),
                split.getShareAmount(),
                split.getSharePercentage()
        );
    }
}
