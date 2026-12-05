package com.fairsplit.service;

import com.fairsplit.domain.GroupBudget;
import com.fairsplit.domain.GroupMember;
import com.fairsplit.domain.enums.GroupActivityType;
import com.fairsplit.domain.enums.GroupRole;
import com.fairsplit.repository.GroupBudgetRepository;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

@Service
public class GroupBudgetService {

    private final GroupBudgetRepository groupBudgetRepository;
    private final GroupService groupService;
    private final GroupActivityService groupActivityService;

    public GroupBudgetService(
            GroupBudgetRepository groupBudgetRepository,
            GroupService groupService,
            GroupActivityService groupActivityService
    ) {
        this.groupBudgetRepository = groupBudgetRepository;
        this.groupService = groupService;
        this.groupActivityService = groupActivityService;
    }

    @Transactional(readOnly = true)
    public List<GroupBudget> getBudgets(Long groupId, Long userId) {
        groupService.getGroupForActiveMember(groupId, userId);
        return groupBudgetRepository.findAllByGroupIdOrderByCurrencyAsc(groupId);
    }

    @Transactional
    public GroupBudget upsertBudget(Long actorUserId, Long groupId, String currency, BigDecimal monthlyLimit) {
        requireManager(actorUserId, groupId);
        String normalizedCurrency = FinancialValues.normalizeCurrency(currency);
        BigDecimal normalizedLimit = FinancialValues.normalizeAmount(monthlyLimit, "Monthly limit");
        if (normalizedLimit.signum() <= 0) {
            throw new IllegalArgumentException("Monthly limit must be greater than zero.");
        }

        Optional<GroupBudget> existingBudget =
                groupBudgetRepository.findByGroupIdAndCurrency(groupId, normalizedCurrency);
        GroupBudget budget = existingBudget.orElseGet(() -> {
            GroupBudget newBudget = new GroupBudget();
            newBudget.setGroupId(groupId);
            newBudget.setCurrency(normalizedCurrency);
            return newBudget;
        });
        budget.setMonthlyLimit(normalizedLimit);
        GroupBudget saved = groupBudgetRepository.save(budget);
        groupActivityService.record(
                groupId,
                actorUserId,
                existingBudget.isEmpty() ? GroupActivityType.BUDGET_CREATED : GroupActivityType.BUDGET_UPDATED,
                (existingBudget.isEmpty() ? "Set " : "Updated ") + normalizedCurrency
                        + " monthly budget to " + normalizedLimit
        );
        return saved;
    }

    @Transactional
    public void deleteBudget(Long actorUserId, Long groupId, String currency) {
        requireManager(actorUserId, groupId);
        String normalizedCurrency = FinancialValues.normalizeCurrency(currency);
        GroupBudget budget = groupBudgetRepository.findByGroupIdAndCurrency(groupId, normalizedCurrency)
                .orElseThrow(() -> new EntityNotFoundException("Group budget was not found."));
        groupBudgetRepository.delete(budget);
        groupActivityService.record(
                groupId,
                actorUserId,
                GroupActivityType.BUDGET_REMOVED,
                "Removed " + normalizedCurrency + " monthly budget"
        );
    }

    private void requireManager(Long actorUserId, Long groupId) {
        GroupMember membership = groupService.getActiveMembersForMember(groupId, actorUserId).stream()
                .filter(member -> member.getId().getUserId().equals(actorUserId))
                .findFirst()
                .orElseThrow(() -> new AccessDeniedException("Active group membership is required."));
        if (membership.getRole() != GroupRole.OWNER && membership.getRole() != GroupRole.ADMIN) {
            throw new AccessDeniedException("Only a group owner or admin may manage budgets.");
        }
    }
}
