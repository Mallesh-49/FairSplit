package com.fairsplit.api.expenses;

import com.fairsplit.domain.RecurringExpense;
import com.fairsplit.domain.RecurringExpenseSplit;
import com.fairsplit.domain.enums.ExpenseSplitType;
import com.fairsplit.domain.enums.RecurrenceFrequency;
import com.fairsplit.domain.enums.RecurringExpenseStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record RecurringExpenseResponse(
        Long id,
        Long groupId,
        Long createdByUserId,
        Long paidByUserId,
        String description,
        String category,
        BigDecimal amount,
        String currency,
        ExpenseSplitType splitType,
        RecurrenceFrequency frequency,
        LocalDate startDate,
        LocalDate nextDueDate,
        LocalDate endDate,
        RecurringExpenseStatus status,
        List<RecurringExpenseParticipantResponse> participants
) {
    public static RecurringExpenseResponse from(
            RecurringExpense recurringExpense,
            List<RecurringExpenseSplit> splits
    ) {
        return new RecurringExpenseResponse(
                recurringExpense.getId(),
                recurringExpense.getGroupId(),
                recurringExpense.getCreatedByUserId(),
                recurringExpense.getPaidByUserId(),
                recurringExpense.getDescription(),
                recurringExpense.getCategory(),
                recurringExpense.getAmount(),
                recurringExpense.getCurrency(),
                recurringExpense.getSplitType(),
                recurringExpense.getFrequency(),
                recurringExpense.getStartDate(),
                recurringExpense.getNextDueDate(),
                recurringExpense.getEndDate(),
                recurringExpense.getStatus(),
                splits.stream().map(RecurringExpenseParticipantResponse::from).toList()
        );
    }
}
