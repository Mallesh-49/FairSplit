package com.fairsplit.service;

import com.fairsplit.domain.Expense;
import com.fairsplit.domain.ExpenseSplit;
import com.fairsplit.domain.ExpenseSplitId;
import com.fairsplit.domain.GroupMember;
import com.fairsplit.domain.enums.ExpenseSplitType;
import com.fairsplit.domain.enums.MembershipStatus;
import com.fairsplit.repository.ExpenseRepository;
import com.fairsplit.repository.ExpenseSplitRepository;
import com.fairsplit.repository.GroupMemberRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class ExpenseService {

    private final ExpenseRepository expenseRepository;
    private final ExpenseSplitRepository expenseSplitRepository;
    private final GroupMemberRepository groupMemberRepository;
    private final GroupService groupService;
    private final ExpenseSplitCalculator splitCalculator;

    public ExpenseService(
            ExpenseRepository expenseRepository,
            ExpenseSplitRepository expenseSplitRepository,
            GroupMemberRepository groupMemberRepository,
            GroupService groupService,
            ExpenseSplitCalculator splitCalculator
    ) {
        this.expenseRepository = expenseRepository;
        this.expenseSplitRepository = expenseSplitRepository;
        this.groupMemberRepository = groupMemberRepository;
        this.groupService = groupService;
        this.splitCalculator = splitCalculator;
    }

    @Transactional
    public Expense createExpense(Long creatorUserId, CreateExpenseCommand command) {
        if (command == null || command.groupId() == null) {
            throw new IllegalArgumentException("Expense group is required.");
        }

        groupService.getGroupForActiveMember(command.groupId(), creatorUserId);
        validateText(command.description(), "Description", 255);
        validateText(command.category(), "Category", 60);
        if (command.expenseDate() == null) {
            throw new IllegalArgumentException("Expense date is required.");
        }

        String currency = normalizeCurrency(command.currency());
        ExpenseSplitCalculator.Calculation calculation = splitCalculator.calculate(
                command.amount(),
                command.splitType(),
                command.participants()
        );

        Set<Long> activeMemberIds = groupMemberRepository
                .findAllById_GroupIdAndStatus(command.groupId(), MembershipStatus.ACTIVE)
                .stream()
                .map(GroupMember::getId)
                .map(id -> id.getUserId())
                .collect(HashSet::new, Set::add, Set::addAll);
        if (command.paidByUserId() == null || !activeMemberIds.contains(command.paidByUserId())) {
            throw new IllegalArgumentException("Payer must be an active member of the group.");
        }
        for (ExpenseSplitCalculator.CalculatedShare share : calculation.shares()) {
            if (!activeMemberIds.contains(share.userId())) {
                throw new IllegalArgumentException("Every split participant must be an active group member.");
            }
        }

        Expense expense = new Expense();
        expense.setGroupId(command.groupId());
        expense.setPaidByUserId(command.paidByUserId());
        expense.setCreatedByUserId(creatorUserId);
        expense.setDescription(command.description());
        expense.setCategory(command.category());
        expense.setAmount(calculation.total());
        expense.setCurrency(currency);
        expense.setSplitType(command.splitType());
        expense.setExpenseDate(command.expenseDate());
        Expense savedExpense = expenseRepository.saveAndFlush(expense);

        List<ExpenseSplit> splits = calculation.shares().stream()
                .map(share -> toEntity(savedExpense.getId(), command.groupId(), share))
                .toList();
        expenseSplitRepository.saveAll(splits);
        return savedExpense;
    }

    @Transactional(readOnly = true)
    public List<Expense> getActiveExpensesForMember(Long groupId, Long userId) {
        groupService.getGroupForActiveMember(groupId, userId);
        return expenseRepository.findAllByGroupIdAndDeletedAtIsNullOrderByExpenseDateDescIdDesc(groupId);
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

    private String normalizeCurrency(String currency) {
        String normalized = currency == null ? "USD" : currency.toUpperCase(Locale.ROOT);
        if (!normalized.matches("[A-Z]{3}")) {
            throw new IllegalArgumentException("Currency must be a three-letter currency code.");
        }
        return normalized;
    }
}
