package com.fairsplit.service;

import com.fairsplit.domain.GroupMember;
import com.fairsplit.domain.GroupMemberId;
import com.fairsplit.domain.User;
import com.fairsplit.domain.enums.ExpenseSplitType;
import com.fairsplit.domain.enums.GroupRole;
import com.fairsplit.domain.enums.MembershipStatus;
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
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class BalanceServiceTests {

    @Autowired
    private BalanceService balanceService;

    @Autowired
    private GroupService groupService;

    @Autowired
    private ExpenseService expenseService;

    @Autowired
    private SettlementService settlementService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private GroupMemberRepository groupMemberRepository;

    @Test
    void onlyCompletedSettlementsChangeCurrencySpecificBalances() {
        User creditor = saveUser("creditor@example.test");
        User debtor = saveUser("debtor@example.test");
        var group = groupService.createGroup(creditor.getId(), "Trip", null);
        addMember(group.getId(), debtor.getId());

        expenseService.createExpense(creditor.getId(), new CreateExpenseCommand(
                group.getId(),
                creditor.getId(),
                "Dinner",
                "Food",
                new BigDecimal("10.0000"),
                "USD",
                ExpenseSplitType.EQUAL,
                LocalDate.of(2026, 12, 3),
                List.of(
                        new ExpenseParticipantInput(creditor.getId(), null, null),
                        new ExpenseParticipantInput(debtor.getId(), null, null)
                )
        ));
        var pending = settlementService.recordSettlement(
                creditor.getId(),
                new CreateSettlementCommand(
                        group.getId(),
                        debtor.getId(),
                        creditor.getId(),
                        new BigDecimal("2.0000"),
                        "USD",
                        null
                )
        );

        Map<Long, BigDecimal> beforeCompletion = balancesByUser(
                balanceService.getBalancesForMember(group.getId(), creditor.getId())
        );
        assertEquals(new BigDecimal("5.0000"), beforeCompletion.get(creditor.getId()));
        assertEquals(new BigDecimal("-5.0000"), beforeCompletion.get(debtor.getId()));

        settlementService.completeSettlement(creditor.getId(), group.getId(), pending.getId());

        Map<Long, BigDecimal> afterCompletion = balancesByUser(
                balanceService.getBalancesForMember(group.getId(), creditor.getId())
        );
        assertEquals(new BigDecimal("3.0000"), afterCompletion.get(creditor.getId()));
        assertEquals(new BigDecimal("-3.0000"), afterCompletion.get(debtor.getId()));
    }

    private Map<Long, BigDecimal> balancesByUser(List<MemberBalance> balances) {
        return balances.stream().collect(Collectors.toMap(
                MemberBalance::userId,
                MemberBalance::netBalance,
                (left, right) -> {
                    throw new AssertionError("Unexpected duplicate currency balance.");
                }
        ));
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
