package com.fairsplit.service;

import com.fairsplit.domain.Expense;
import com.fairsplit.domain.ExpenseSplit;
import com.fairsplit.domain.GroupMember;
import com.fairsplit.domain.Settlement;
import com.fairsplit.domain.enums.SettlementStatus;
import com.fairsplit.repository.ExpenseRepository;
import com.fairsplit.repository.ExpenseSplitRepository;
import com.fairsplit.repository.GroupMemberRepository;
import com.fairsplit.repository.SettlementRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;

@Service
public class BalanceService {

    private final GroupService groupService;
    private final GroupMemberRepository groupMemberRepository;
    private final ExpenseRepository expenseRepository;
    private final ExpenseSplitRepository expenseSplitRepository;
    private final SettlementRepository settlementRepository;

    public BalanceService(
            GroupService groupService,
            GroupMemberRepository groupMemberRepository,
            ExpenseRepository expenseRepository,
            ExpenseSplitRepository expenseSplitRepository,
            SettlementRepository settlementRepository
    ) {
        this.groupService = groupService;
        this.groupMemberRepository = groupMemberRepository;
        this.expenseRepository = expenseRepository;
        this.expenseSplitRepository = expenseSplitRepository;
        this.settlementRepository = settlementRepository;
    }

    @Transactional(readOnly = true)
    public List<MemberBalance> getBalancesForMember(Long groupId, Long userId) {
        groupService.getGroupForActiveMember(groupId, userId);
        List<GroupMember> memberships = groupMemberRepository.findAllById_GroupId(groupId);
        Set<Long> groupMemberIds = memberships.stream()
                .map(GroupMember::getId)
                .map(id -> id.getUserId())
                .collect(Collectors.toSet());

        List<Expense> expenses = expenseRepository
                .findAllByGroupIdAndDeletedAtIsNullOrderByExpenseDateDescIdDesc(groupId);
        Set<Long> expenseIds = expenses.stream()
                .map(Expense::getId)
                .collect(Collectors.toSet());
        Map<Long, List<ExpenseSplit>> splitsByExpenseId = expenseSplitRepository
                .findAllByGroupId(groupId)
                .stream()
                .filter(split -> expenseIds.contains(split.getId().getExpenseId()))
                .collect(Collectors.groupingBy(split -> split.getId().getExpenseId()));

        Map<String, Map<Long, BigDecimal>> balances = new TreeMap<>();
        for (Expense expense : expenses) {
            List<ExpenseSplit> splits = splitsByExpenseId.get(expense.getId());
            if (splits == null || splits.isEmpty()) {
                throw new IllegalStateException("An active expense must have at least one split.");
            }
            BigDecimal splitTotal = splits.stream()
                    .map(ExpenseSplit::getShareAmount)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            if (splitTotal.compareTo(expense.getAmount()) != 0) {
                throw new IllegalStateException("Expense split amounts do not match the expense total.");
            }

            Map<Long, BigDecimal> currencyBalances = currencyBalances(
                    balances, expense.getCurrency(), groupMemberIds
            );
            add(currencyBalances, expense.getPaidByUserId(), expense.getAmount());
            for (ExpenseSplit split : splits) {
                add(currencyBalances, split.getId().getUserId(), split.getShareAmount().negate());
            }
        }

        List<Settlement> completedSettlements = settlementRepository
                .findAllByGroupIdAndStatusOrderByCreatedAtDesc(groupId, SettlementStatus.COMPLETED);
        for (Settlement settlement : completedSettlements) {
            Map<Long, BigDecimal> currencyBalances = currencyBalances(
                    balances, settlement.getCurrency(), groupMemberIds
            );
            add(currencyBalances, settlement.getFromUserId(), settlement.getAmount());
            add(currencyBalances, settlement.getToUserId(), settlement.getAmount().negate());
        }

        List<MemberBalance> result = new ArrayList<>();
        balances.forEach((currency, memberBalances) -> memberBalances.forEach(
                (memberId, netBalance) -> result.add(new MemberBalance(memberId, currency, netBalance))
        ));
        return List.copyOf(result);
    }

    private Map<Long, BigDecimal> currencyBalances(
            Map<String, Map<Long, BigDecimal>> balances,
            String currency,
            Set<Long> groupMemberIds
    ) {
        return balances.computeIfAbsent(currency, ignored -> {
            Map<Long, BigDecimal> memberBalances = new TreeMap<>();
            for (Long memberId : groupMemberIds) {
                memberBalances.put(memberId, BigDecimal.ZERO.setScale(FinancialValues.AMOUNT_SCALE));
            }
            return memberBalances;
        });
    }

    private void add(Map<Long, BigDecimal> balances, Long memberId, BigDecimal amount) {
        BigDecimal current = balances.get(memberId);
        if (current == null) {
            throw new IllegalStateException("A financial record references a user outside its group.");
        }
        balances.put(memberId, current.add(amount));
    }
}
