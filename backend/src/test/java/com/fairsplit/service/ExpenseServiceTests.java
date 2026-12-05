package com.fairsplit.service;

import com.fairsplit.domain.Expense;
import com.fairsplit.domain.ExpenseSplit;
import com.fairsplit.domain.GroupMember;
import com.fairsplit.domain.GroupMemberId;
import com.fairsplit.domain.User;
import com.fairsplit.domain.enums.ExpenseSplitType;
import com.fairsplit.domain.enums.GroupRole;
import com.fairsplit.domain.enums.MembershipStatus;
import com.fairsplit.repository.ExpenseRepository;
import com.fairsplit.repository.ExpenseSplitRepository;
import com.fairsplit.repository.GroupMemberRepository;
import com.fairsplit.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ExpenseServiceTests {

    @Autowired
    private ExpenseService expenseService;

    @Autowired
    private BalanceService balanceService;

    @Autowired
    private GroupService groupService;

    @Autowired
    private ExpenseRepository expenseRepository;

    @Autowired
    private ExpenseSplitRepository expenseSplitRepository;

    @Autowired
    private GroupMemberRepository groupMemberRepository;

    @Autowired
    private UserRepository userRepository;

    @Test
    void createsExpenseAndPersistsDeterministicEqualSplits() {
        User creator = saveUser("creator@example.test");
        User memberTwo = saveUser("member-two@example.test");
        User memberThree = saveUser("member-three@example.test");
        var group = groupService.createGroup(creator.getId(), "Trip", null);
        addMember(group.getId(), memberTwo.getId());
        addMember(group.getId(), memberThree.getId());

        Expense expense = expenseService.createExpense(creator.getId(), new CreateExpenseCommand(
                group.getId(),
                creator.getId(),
                "Dinner",
                "Food",
                new BigDecimal("10"),
                null,
                ExpenseSplitType.EQUAL,
                LocalDate.of(2026, 12, 3),
                List.of(
                        new ExpenseParticipantInput(memberThree.getId(), null, null),
                        new ExpenseParticipantInput(creator.getId(), null, null),
                        new ExpenseParticipantInput(memberTwo.getId(), null, null)
                )
        ));

        List<ExpenseSplit> splits = expenseSplitRepository.findAllById_ExpenseId(expense.getId());
        Map<Long, ExpenseSplit> splitByUser = splits.stream()
                .collect(Collectors.toMap(split -> split.getId().getUserId(), Function.identity()));
        assertEquals(new BigDecimal("10.0000"), expense.getAmount());
        assertEquals(new BigDecimal("3.3334"), splitByUser.get(creator.getId()).getShareAmount());
        assertEquals(new BigDecimal("3.3333"), splitByUser.get(memberTwo.getId()).getShareAmount());
        assertEquals(new BigDecimal("3.3333"), splitByUser.get(memberThree.getId()).getShareAmount());
    }

    @Test
    void rejectsExpenseWhenSplitParticipantIsNotAnActiveGroupMember() {
        User creator = saveUser("creator@example.test");
        User outsider = saveUser("outsider@example.test");
        var group = groupService.createGroup(creator.getId(), "Trip", null);

        assertThrows(IllegalArgumentException.class, () -> expenseService.createExpense(
                creator.getId(),
                new CreateExpenseCommand(
                        group.getId(),
                        creator.getId(),
                        "Dinner",
                        "Food",
                        new BigDecimal("10.0000"),
                        "USD",
                        ExpenseSplitType.EQUAL,
                        LocalDate.of(2026, 12, 3),
                        List.of(new ExpenseParticipantInput(outsider.getId(), null, null))
                )
        ));
        assertEquals(0, expenseRepository.count());
    }

    @Test
    void updatesExpenseDetailsAndReplacesItsSplits() {
        User owner = saveUser("owner@example.test");
        User creator = saveUser("creator@example.test");
        User unrelatedFormerMember = saveUser("unrelated-former@example.test");
        var group = groupService.createGroup(owner.getId(), "Trip", null);
        addMember(group.getId(), creator.getId());
        addMember(group.getId(), unrelatedFormerMember.getId());
        Expense expense = expenseService.createExpense(creator.getId(), new CreateExpenseCommand(
                group.getId(),
                creator.getId(),
                "Dinner",
                "Food",
                new BigDecimal("10.00"),
                "USD",
                ExpenseSplitType.EQUAL,
                LocalDate.of(2026, 12, 3),
                List.of(
                        new ExpenseParticipantInput(owner.getId(), null, null),
                        new ExpenseParticipantInput(creator.getId(), null, null)
                )
        ));
        setMembershipStatus(group.getId(), creator.getId(), MembershipStatus.LEFT);
        setMembershipStatus(group.getId(), unrelatedFormerMember.getId(), MembershipStatus.LEFT);

        Expense updated = expenseService.updateExpense(owner.getId(), group.getId(), expense.getId(),
                new CreateExpenseCommand(
                        group.getId(),
                        creator.getId(),
                        "Updated dinner",
                        "Restaurant",
                        new BigDecimal("18.00"),
                        "EUR",
                        ExpenseSplitType.CUSTOM,
                        LocalDate.of(2026, 12, 4),
                        List.of(
                                new ExpenseParticipantInput(owner.getId(), new BigDecimal("10"), null),
                                new ExpenseParticipantInput(creator.getId(), new BigDecimal("8"), null)
                        )
                ));

        List<ExpenseSplit> updatedSplits = expenseSplitRepository.findAllById_ExpenseId(expense.getId());
        assertEquals("Updated dinner", updated.getDescription());
        assertEquals("Restaurant", updated.getCategory());
        assertEquals(creator.getId(), updated.getPaidByUserId());
        assertEquals(new BigDecimal("18.0000"), updated.getAmount());
        assertEquals("EUR", updated.getCurrency());
        assertEquals(ExpenseSplitType.CUSTOM, updated.getSplitType());
        assertEquals(2, updatedSplits.size());
        assertTrue(updatedSplits.stream().anyMatch(
                split -> split.getId().getUserId().equals(owner.getId())
                        && split.getShareAmount().compareTo(new BigDecimal("10")) == 0
        ));
        assertThrows(IllegalArgumentException.class, () -> expenseService.updateExpense(
                owner.getId(),
                group.getId(),
                expense.getId(),
                new CreateExpenseCommand(
                        group.getId(),
                        creator.getId(),
                        "Updated dinner",
                        "Restaurant",
                        new BigDecimal("18.00"),
                        "EUR",
                        ExpenseSplitType.CUSTOM,
                        LocalDate.of(2026, 12, 4),
                        List.of(
                                new ExpenseParticipantInput(owner.getId(), new BigDecimal("8"), null),
                                new ExpenseParticipantInput(creator.getId(), new BigDecimal("8"), null),
                                new ExpenseParticipantInput(unrelatedFormerMember.getId(), new BigDecimal("2"), null)
                        )
                )
        ));
    }

    @Test
    void onlyCreatorOrGroupManagersMayEditOrDeleteExpenses() {
        User owner = saveUser("owner@example.test");
        User creator = saveUser("creator@example.test");
        User admin = saveUser("admin@example.test");
        User otherMember = saveUser("other@example.test");
        var group = groupService.createGroup(owner.getId(), "Trip", null);
        addMember(group.getId(), creator.getId());
        addMember(group.getId(), admin.getId(), GroupRole.ADMIN);
        addMember(group.getId(), otherMember.getId());
        Expense expense = expenseService.createExpense(creator.getId(), new CreateExpenseCommand(
                group.getId(),
                creator.getId(),
                "Dinner",
                "Food",
                new BigDecimal("10.00"),
                "USD",
                ExpenseSplitType.EQUAL,
                LocalDate.of(2026, 12, 3),
                List.of(new ExpenseParticipantInput(creator.getId(), null, null))
        ));
        CreateExpenseCommand replacement = new CreateExpenseCommand(
                group.getId(),
                creator.getId(),
                "Dinner",
                "Food",
                new BigDecimal("10.00"),
                "USD",
                ExpenseSplitType.EQUAL,
                LocalDate.of(2026, 12, 3),
                List.of(new ExpenseParticipantInput(creator.getId(), null, null))
        );

        assertThrows(
                AccessDeniedException.class,
                () -> expenseService.updateExpense(otherMember.getId(), group.getId(), expense.getId(), replacement)
        );
        assertThrows(
                AccessDeniedException.class,
                () -> expenseService.deleteExpense(otherMember.getId(), group.getId(), expense.getId())
        );
        assertEquals(
                "Dinner",
                expenseService.updateExpense(creator.getId(), group.getId(), expense.getId(), replacement)
                        .getDescription()
        );
        assertEquals(
                "Dinner",
                expenseService.updateExpense(owner.getId(), group.getId(), expense.getId(), replacement)
                        .getDescription()
        );
        assertEquals(
                "Dinner",
                expenseService.updateExpense(admin.getId(), group.getId(), expense.getId(), replacement)
                        .getDescription()
        );
        expenseService.deleteExpense(creator.getId(), group.getId(), expense.getId());
        assertTrue(expenseRepository.findById(expense.getId()).orElseThrow().getDeletedAt() != null);
    }

    @Test
    void softDeleteHidesExpenseFromListsAndBalancesButKeepsItsAuditRecord() {
        User owner = saveUser("owner@example.test");
        User member = saveUser("member@example.test");
        var group = groupService.createGroup(owner.getId(), "Trip", null);
        addMember(group.getId(), member.getId());
        Expense expense = expenseService.createExpense(owner.getId(), new CreateExpenseCommand(
                group.getId(),
                owner.getId(),
                "Dinner",
                "Food",
                new BigDecimal("10.00"),
                "USD",
                ExpenseSplitType.EQUAL,
                LocalDate.of(2026, 12, 3),
                List.of(
                        new ExpenseParticipantInput(owner.getId(), null, null),
                        new ExpenseParticipantInput(member.getId(), null, null)
                )
        ));

        expenseService.deleteExpense(owner.getId(), group.getId(), expense.getId());

        assertTrue(expenseRepository.findById(expense.getId()).orElseThrow().getDeletedAt() != null);
        assertFalse(expenseService.getActiveExpensesForMember(group.getId(), owner.getId())
                .stream().anyMatch(activeExpense -> activeExpense.getId().equals(expense.getId())));
        assertTrue(balanceService.getBalancesForMember(group.getId(), owner.getId()).isEmpty());
        assertEquals(2, expenseSplitRepository.findAllById_ExpenseId(expense.getId()).size());
    }

    private User saveUser(String email) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash("x".repeat(60));
        user.setDisplayName("Test user");
        return userRepository.save(user);
    }

    private void addMember(Long groupId, Long userId) {
        addMember(groupId, userId, GroupRole.MEMBER);
    }

    private void addMember(Long groupId, Long userId, GroupRole role) {
        GroupMember member = new GroupMember();
        member.setId(new GroupMemberId(groupId, userId));
        member.setRole(role);
        member.setStatus(MembershipStatus.ACTIVE);
        groupMemberRepository.save(member);
    }

    private void setMembershipStatus(Long groupId, Long userId, MembershipStatus status) {
        GroupMember member = groupMemberRepository.findById(new GroupMemberId(groupId, userId)).orElseThrow();
        member.setStatus(status);
    }
}
