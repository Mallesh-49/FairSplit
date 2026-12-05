package com.fairsplit.api.expenses;

import com.fairsplit.domain.enums.ExpenseSplitType;
import com.fairsplit.service.CreateExpenseCommand;
import com.fairsplit.service.ExpenseParticipantInput;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public record ExpenseRequest(
        @NotNull Long paidByUserId,
        @NotBlank @Size(max = 255) String description,
        @NotBlank @Size(max = 60) String category,
        @NotNull BigDecimal amount,
        @NotBlank @Size(min = 3, max = 3) String currency,
        @NotNull ExpenseSplitType splitType,
        @NotNull LocalDate expenseDate,
        @NotEmpty List<@NotNull @Valid ExpenseParticipantRequest> participants
) {
    public CreateExpenseCommand toCommand(Long groupId) {
        List<ExpenseParticipantInput> inputs = participants.stream()
                .map(participant -> new ExpenseParticipantInput(
                        participant.userId(),
                        participant.shareAmount(),
                        participant.sharePercentage()
                ))
                .toList();
        return new CreateExpenseCommand(
                groupId,
                paidByUserId,
                description,
                category,
                amount,
                currency,
                splitType,
                expenseDate,
                inputs
        );
    }
}
