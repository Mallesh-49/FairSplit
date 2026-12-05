package com.fairsplit.api.groups;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record UpsertGroupBudgetRequest(
        @NotBlank
        @Size(max = 3)
        String currency,
        @NotNull
        @DecimalMin(value = "0", inclusive = false)
        BigDecimal monthlyLimit
) {
}
