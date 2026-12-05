package com.fairsplit.api.groups;

import com.fairsplit.api.common.AuthenticatedUser;
import com.fairsplit.domain.GroupBudget;
import com.fairsplit.service.GroupBudgetService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/groups/{groupId}/budgets")
public class GroupBudgetController {

    private final GroupBudgetService groupBudgetService;

    public GroupBudgetController(GroupBudgetService groupBudgetService) {
        this.groupBudgetService = groupBudgetService;
    }

    @GetMapping
    public List<GroupBudgetResponse> getBudgets(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long groupId
    ) {
        return groupBudgetService.getBudgets(groupId, AuthenticatedUser.id(jwt)).stream()
                .map(GroupBudgetResponse::from)
                .toList();
    }

    @PutMapping
    public GroupBudgetResponse upsertBudget(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long groupId,
            @Valid @RequestBody UpsertGroupBudgetRequest request
    ) {
        GroupBudget budget = groupBudgetService.upsertBudget(
                AuthenticatedUser.id(jwt),
                groupId,
                request.currency(),
                request.monthlyLimit()
        );
        return GroupBudgetResponse.from(budget);
    }

    @DeleteMapping("/{currency}")
    public ResponseEntity<Void> deleteBudget(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long groupId,
            @PathVariable String currency
    ) {
        groupBudgetService.deleteBudget(AuthenticatedUser.id(jwt), groupId, currency);
        return ResponseEntity.noContent().build();
    }
}
