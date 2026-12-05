package com.fairsplit.api.groups;

import com.fairsplit.domain.GroupBudget;

import java.math.BigDecimal;

public record GroupBudgetResponse(
        Long id,
        Long groupId,
        String currency,
        BigDecimal monthlyLimit
) {
    public static GroupBudgetResponse from(GroupBudget budget) {
        return new GroupBudgetResponse(
                budget.getId(),
                budget.getGroupId(),
                budget.getCurrency(),
                budget.getMonthlyLimit()
        );
    }
}
