package com.fairsplit.api.groups;

import com.fairsplit.domain.ExpenseGroup;

import java.time.LocalDateTime;

public record GroupResponse(
        Long id,
        String name,
        String description,
        Long createdByUserId,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public static GroupResponse from(ExpenseGroup group) {
        return new GroupResponse(
                group.getId(),
                group.getName(),
                group.getDescription(),
                group.getCreatedByUserId(),
                group.getCreatedAt(),
                group.getUpdatedAt()
        );
    }
}
