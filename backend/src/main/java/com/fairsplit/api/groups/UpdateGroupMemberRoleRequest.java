package com.fairsplit.api.groups;

import com.fairsplit.domain.enums.GroupRole;
import jakarta.validation.constraints.NotNull;

public record UpdateGroupMemberRoleRequest(@NotNull GroupRole role) {
}
