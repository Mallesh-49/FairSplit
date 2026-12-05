package com.fairsplit.api.expenses;

import com.fairsplit.domain.RecurringExpenseSplit;

import java.math.BigDecimal;

public record RecurringExpenseParticipantResponse(
        Long userId,
        BigDecimal amount,
        BigDecimal percentage
) {
    public static RecurringExpenseParticipantResponse from(RecurringExpenseSplit split) {
        return new RecurringExpenseParticipantResponse(
                split.getUserId(),
                split.getShareAmount(),
                split.getSharePercentage()
        );
    }
}
