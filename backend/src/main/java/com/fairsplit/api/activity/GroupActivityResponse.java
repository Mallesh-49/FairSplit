package com.fairsplit.api.activity;

import com.fairsplit.domain.GroupActivity;
import com.fairsplit.domain.enums.GroupActivityType;

import java.time.LocalDateTime;

public record GroupActivityResponse(
        Long id,
        Long groupId,
        Long actorUserId,
        GroupActivityType eventType,
        String summary,
        LocalDateTime createdAt
) {
    public static GroupActivityResponse from(GroupActivity activity) {
        return new GroupActivityResponse(
                activity.getId(),
                activity.getGroupId(),
                activity.getActorUserId(),
                activity.getEventType(),
                activity.getSummary(),
                activity.getCreatedAt()
        );
    }
}
