package com.fairsplit.service;

import com.fairsplit.domain.enums.ExpenseSplitType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record CreateExpenseCommand(
        Long groupId,
        Long paidByUserId,
        String description,
        String category,
        BigDecimal amount,
        String currency,
        ExpenseSplitType splitType,
        LocalDate expenseDate,
        List<ExpenseParticipantInput> participants
) {
    public CreateExpenseCommand {
        if (participants != null) {
            participants = List.copyOf(participants);
        }
    }
}
