package com.fairsplit.api.expenses;

import com.fairsplit.domain.enums.RecurrenceFrequency;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record CreateRecurringExpenseRequest(
        @NotNull @Valid ExpenseRequest template,
        @NotNull RecurrenceFrequency frequency,
        LocalDate endDate
) {
}
