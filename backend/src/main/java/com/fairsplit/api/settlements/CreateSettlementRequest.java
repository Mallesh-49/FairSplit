package com.fairsplit.api.settlements;

import com.fairsplit.service.CreateSettlementCommand;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record CreateSettlementRequest(
        @NotNull Long fromUserId,
        @NotNull Long toUserId,
        @NotNull BigDecimal amount,
        @NotBlank @Size(min = 3, max = 3) String currency,
        @Size(max = 255) String note
) {
    public CreateSettlementCommand toCommand(Long groupId) {
        return new CreateSettlementCommand(
                groupId,
                fromUserId,
                toUserId,
                amount,
                currency,
                note
        );
    }
}
