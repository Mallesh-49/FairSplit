package com.fairsplit.api.groups;

import com.fairsplit.domain.GroupMember;
import com.fairsplit.domain.enums.GroupRole;
import com.fairsplit.domain.enums.MembershipStatus;

import java.time.LocalDateTime;

public record GroupMemberResponse(
        Long userId,
        GroupRole role,
        MembershipStatus status,
        LocalDateTime joinedAt
) {
    public static GroupMemberResponse from(GroupMember member) {
        return new GroupMemberResponse(
                member.getId().getUserId(),
                member.getRole(),
                member.getStatus(),
                member.getJoinedAt()
        );
    }
}
