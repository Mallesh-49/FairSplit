package com.fairsplit.api.groups;

import jakarta.validation.constraints.NotNull;

public record TransferGroupOwnershipRequest(@NotNull Long newOwnerUserId) {
}
