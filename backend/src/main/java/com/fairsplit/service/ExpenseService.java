package com.fairsplit.service;

import com.fairsplit.domain.Expense;
import com.fairsplit.domain.ExpenseSplit;
import com.fairsplit.domain.ExpenseSplitId;
import com.fairsplit.domain.GroupMember;
import com.fairsplit.domain.GroupMemberId;
import com.fairsplit.domain.enums.ExpenseSplitType;
import com.fairsplit.domain.enums.GroupRole;
import com.fairsplit.domain.enums.MembershipStatus;
import com.fairsplit.domain.enums.GroupActivityType;
import com.fairsplit.repository.ExpenseRepository;
import com.fairsplit.repository.ExpenseSplitRepository;
import com.fairsplit.repository.GroupMemberRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class ExpenseService {

    private final ExpenseRepository expenseRepository;
    private final ExpenseSplitRepository expenseSplitRepository;
    private final GroupMemberRepository groupMemberRepository;
    private final GroupService groupService;
    private final ExpenseSplitCalculator splitCalculator;
    private final EntityManager entityManager;
    private final GroupActivityService groupActivityService;

    public ExpenseService(
            ExpenseRepository expenseRepository,
            ExpenseSplitRepository expenseSplitRepository,
            GroupMemberRepository groupMemberRepository,
            GroupService groupService,
            ExpenseSplitCalculator splitCalculator,
            EntityManager entityManager,
            GroupActivityService groupActivityService
    ) {
        this.expenseRepository = expenseRepository;
        this.expenseSplitRepository = expenseSplitRepository;
        this.groupMemberRepository = groupMemberRepository;
        this.groupService = groupService;
        this.splitCalculator = splitCalculator;
        this.entityManager = entityManager;
        this.groupActivityService = groupActivityService;
    }

    @Transactional
    public Expense createExpense(Long creatorUserId, CreateExpenseCommand command) {
        if (command == null || command.groupId() == null) {
            throw new IllegalArgumentException("Expense group is required.");
        }

        groupService.getGroupForActiveMember(command.groupId(), creatorUserId);
        ValidatedExpense validated = validateCommand(command, Set.of());

        Expense expense = new Expense();
        expense.setGroupId(command.groupId());
        expense.setCreatedByUserId(creatorUserId);
        applyDetails(expense, command, validated);
        Expense savedExpense = expenseRepository.saveAndFlush(expense);
        saveSplits(savedExpense, command.groupId(), validated.calculation());
        groupActivityService.record(
                command.groupId(),
                creatorUserId,
                GroupActivityType.EXPENSE_CREATED,
                "Added " + savedExpense.getDescription() + " (" + savedExpense.getAmount()
                        + " " + savedExpense.getCurrency() + ")"
        );
        return savedExpense;
    }

    public void validateNewExpense(Long creatorUserId, CreateExpenseCommand command) {
        if (command == null || command.groupId() == null) {
            throw new IllegalArgumentException("Expense group is required.");
        }
        groupService.getGroupForActiveMember(command.groupId(), creatorUserId);
        validateCommand(command, Set.of());
    }

    @Transactional
    public Expense updateExpense(
            Long actorUserId,
            Long groupId,
            Long expenseId,
            CreateExpenseCommand command
    ) {
        if (groupId == null || command == null || !groupId.equals(command.groupId())) {
            throw new IllegalArgumentException("Expense group is required and must match the request.");
        }

        Expense expense = getEditableExpense(actorUserId, groupId, expenseId);
        Set<Long> previouslyAssociatedMemberIds = new HashSet<>();
        previouslyAssociatedMemberIds.add(expense.getPaidByUserId());
        expenseSplitRepository.findAllById_ExpenseId(expenseId).stream()
                .map(split -> split.getId().getUserId())
                .forEach(previouslyAssociatedMemberIds::add);
        ValidatedExpense validated = validateCommand(command, previouslyAssociatedMemberIds);
        applyDetails(expense, command, validated);
        Expense savedExpense = expenseRepository.saveAndFlush(expense);
        replaceSplits(savedExpense, groupId, validated.calculation());
        groupActivityService.record(
                groupId,
                actorUserId,
                GroupActivityType.EXPENSE_UPDATED,
                "Updated " + savedExpense.getDescription()
        );
        return savedExpense;
    }

    @Transactional
    public void deleteExpense(Long actorUserId, Long groupId, Long expenseId) {
        Expense expense = getEditableExpense(actorUserId, groupId, expenseId);
        expense.setDeletedAt(LocalDateTime.now(Clock.systemUTC()));
        groupActivityService.record(
                groupId,
                actorUserId,
                GroupActivityType.EXPENSE_DELETED,
                "Deleted " + expense.getDescription()
        );
    }

    @Transactional(readOnly = true)
    public List<Expense> getActiveExpensesForMember(Long groupId, Long userId) {
        groupService.getGroupForActiveMember(groupId, userId);
        return expenseRepository.findAllByGroupIdAndDeletedAtIsNullOrderByExpenseDateDescIdDesc(groupId);
    }

    private Expense getEditableExpense(Long actorUserId, Long groupId, Long expenseId) {
        groupService.getGroupForActiveMember(groupId, actorUserId);
        Expense expense = expenseRepository.findByIdAndGroupIdAndDeletedAtIsNull(expenseId, groupId)
                .orElseThrow(() -> new EntityNotFoundException("Expense was not found."));
        requireExpenseManager(expense, actorUserId);
        return expense;
    }

    private void requireExpenseManager(Expense expense, Long actorUserId) {
        if (actorUserId.equals(expense.getCreatedByUserId())) {
            return;
        }
        GroupMember membership = groupMemberRepository.findById(
                new GroupMemberId(expense.getGroupId(), actorUserId)
        ).orElseThrow(() -> new AccessDeniedException("Active group membership is required."));
        if (membership.getRole() != GroupRole.OWNER && membership.getRole() != GroupRole.ADMIN) {
            throw new AccessDeniedException(
                    "Only the expense creator, a group owner, or an admin may change this expense."
            );
        }
    }

    private ValidatedExpense validateCommand(
            CreateExpenseCommand command,
            Set<Long> previouslyAssociatedMemberIds
    ) {
        validateText(command.description(), "Description", 255);
        validateText(command.category(), "Category", 60);
        if (command.expenseDate() == null) {
            throw new IllegalArgumentException("Expense date is required.");
        }

        String currency = FinancialValues.normalizeCurrency(command.currency());
        ExpenseSplitCalculator.Calculation calculation = splitCalculator.calculate(
                command.amount(),
                command.splitType(),
                command.participants()
        );
        Set<Long> groupMemberIds = groupMemberRepository.findAllById_GroupIdAndStatus(
                        command.groupId(),
                        MembershipStatus.ACTIVE
                ).stream()
                .map(GroupMember::getId)
                .map(GroupMemberId::getUserId)
                .collect(HashSet::new, Set::add, Set::addAll);
        groupMemberIds.addAll(previouslyAssociatedMemberIds);
        String memberRequirement = previouslyAssociatedMemberIds.isEmpty()
                ? "an active member of the group"
                : "an active member or a member already associated with this expense";
        if (command.paidByUserId() == null || !groupMemberIds.contains(command.paidByUserId())) {
            throw new IllegalArgumentException("Payer must be " + memberRequirement + ".");
        }
        for (ExpenseSplitCalculator.CalculatedShare share : calculation.shares()) {
            if (!groupMemberIds.contains(share.userId())) {
                throw new IllegalArgumentException(
                        "Every split participant must be " + memberRequirement + "."
                );
            }
        }
        return new ValidatedExpense(calculation, currency);
    }

    private void applyDetails(
            Expense expense,
            CreateExpenseCommand command,
            ValidatedExpense validated
    ) {
        expense.setPaidByUserId(command.paidByUserId());
        expense.setDescription(command.description());
        expense.setCategory(command.category());
        expense.setAmount(validated.calculation().total());
        expense.setCurrency(validated.currency());
        expense.setSplitType(command.splitType());
        expense.setExpenseDate(command.expenseDate());
    }

    private void saveSplits(
            Expense expense,
            Long groupId,
            ExpenseSplitCalculator.Calculation calculation
    ) {
        List<ExpenseSplit> splits = calculation.shares().stream()
                .map(share -> toEntity(expense.getId(), groupId, share))
                .toList();
        expenseSplitRepository.saveAll(splits);
    }

    private void replaceSplits(
            Expense expense,
            Long groupId,
            ExpenseSplitCalculator.Calculation calculation
    ) {
        List<ExpenseSplit> currentSplits =
                expenseSplitRepository.findAllById_ExpenseId(expense.getId());
        Set<Long> desiredUserIds = calculation.shares().stream()
                .map(ExpenseSplitCalculator.CalculatedShare::userId)
                .collect(HashSet::new, Set::add, Set::addAll);
        List<ExpenseSplit> removedSplits = currentSplits.stream()
                .filter(split -> !desiredUserIds.contains(split.getId().getUserId()))
                .toList();
        expenseSplitRepository.deleteAll(removedSplits);
        expenseSplitRepository.flush();

        Map<Long, ExpenseSplit> currentByUserId = currentSplits.stream()
                .collect(Collectors.toMap(
                        split -> split.getId().getUserId(),
                        split -> split
                ));
        for (ExpenseSplitCalculator.CalculatedShare share : calculation.shares()) {
            ExpenseSplit existing = currentByUserId.get(share.userId());
            if (existing == null) {
                entityManager.persist(toEntity(expense.getId(), groupId, share));
            } else {
                existing.setShareAmount(share.amount());
                existing.setSharePercentage(share.percentage());
            }
        }
    }

    private ExpenseSplit toEntity(
            Long expenseId,
            Long groupId,
            ExpenseSplitCalculator.CalculatedShare share
    ) {
        ExpenseSplit split = new ExpenseSplit();
        split.setId(new ExpenseSplitId(expenseId, share.userId()));
        split.setGroupId(groupId);
        split.setShareAmount(share.amount());
        split.setSharePercentage(share.percentage());
        return split;
    }

    private void validateText(String value, String fieldName, int maxLength) {
        if (value == null || value.isBlank() || value.length() > maxLength) {
            throw new IllegalArgumentException(
                    fieldName + " must contain 1 to " + maxLength + " characters."
            );
        }
    }

    private record ValidatedExpense(
            ExpenseSplitCalculator.Calculation calculation,
            String currency
    ) {
    }

}
