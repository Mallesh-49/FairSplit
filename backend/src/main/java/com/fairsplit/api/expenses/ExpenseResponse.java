package com.fairsplit.api.expenses;

import com.fairsplit.domain.Expense;
import com.fairsplit.domain.ExpenseSplit;
import com.fairsplit.domain.enums.ExpenseSplitType;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record ExpenseResponse(
        Long id,
        Long groupId,
        Long paidByUserId,
        Long createdByUserId,
        String description,
        String category,
        BigDecimal amount,
        String currency,
        ExpenseSplitType splitType,
        LocalDate expenseDate,
        LocalDateTime createdAt,
        List<ExpenseShareResponse> splits
) {
    public static ExpenseResponse from(Expense expense, List<ExpenseSplit> splits) {
        return new ExpenseResponse(
                expense.getId(),
                expense.getGroupId(),
                expense.getPaidByUserId(),
                expense.getCreatedByUserId(),
                expense.getDescription(),
                expense.getCategory(),
                expense.getAmount(),
                expense.getCurrency(),
                expense.getSplitType(),
                expense.getExpenseDate(),
                expense.getCreatedAt(),
                splits.stream().map(ExpenseShareResponse::from).toList()
        );
    }
}
