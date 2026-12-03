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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ExpenseServiceTests {

    @Autowired
    private ExpenseService expenseService;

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

    private User saveUser(String email) {
        User user = new User();
        user.setEmail(email);
        user.setPasswordHash("x".repeat(60));
        user.setDisplayName("Test user");
        return userRepository.save(user);
    }

    private void addMember(Long groupId, Long userId) {
        GroupMember member = new GroupMember();
        member.setId(new GroupMemberId(groupId, userId));
        member.setRole(GroupRole.MEMBER);
        member.setStatus(MembershipStatus.ACTIVE);
        groupMemberRepository.save(member);
    }
}
