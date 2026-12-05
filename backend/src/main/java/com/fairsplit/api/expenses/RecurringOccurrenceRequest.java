package com.fairsplit.api.expenses;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record RecurringOccurrenceRequest(@NotNull LocalDate expectedDueDate) {
}
