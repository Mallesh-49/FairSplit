package com.fairsplit.service;

import com.fairsplit.api.expenses.CreateRecurringExpenseRequest;
import com.fairsplit.api.expenses.ExpenseParticipantRequest;
import com.fairsplit.api.expenses.ExpenseRequest;
import com.fairsplit.domain.Expense;
import com.fairsplit.domain.GroupMember;
import com.fairsplit.domain.GroupMemberId;
import com.fairsplit.domain.RecurringExpense;
import com.fairsplit.domain.User;
import com.fairsplit.domain.enums.ExpenseSplitType;
import com.fairsplit.domain.enums.GroupRole;
import com.fairsplit.domain.enums.MembershipStatus;
import com.fairsplit.domain.enums.RecurrenceFrequency;
import com.fairsplit.domain.enums.RecurringExpenseStatus;
import com.fairsplit.repository.ExpenseRepository;
import com.fairsplit.repository.ExpenseSplitRepository;
import com.fairsplit.repository.GroupMemberRepository;
import com.fairsplit.repository.RecurringExpenseRepository;
import com.fairsplit.repository.RecurringExpenseSplitRepository;
import com.fairsplit.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class RecurringExpenseServiceTests {

    @Autowired
    private RecurringExpenseService recurringExpenseService;

    @Autowired
    private GroupService groupService;

    @Autowired
    private ExpenseRepository expenseRepository;

    @Autowired
    private ExpenseSplitRepository expenseSplitRepository;

    @Autowired
    private RecurringExpenseRepository recurringExpenseRepository;

    @Autowired
    private RecurringExpenseSplitRepository recurringExpenseSplitRepository;

    @Autowired
    private GroupMemberRepository groupMemberRepository;

    @Autowired
    private UserRepository userRepository;

    @Test
    void createsReminderWithoutAnExpenseAndConfirmationCreatesOnlyOneOccurrence() {
        User owner = saveUser("owner@example.test");
        User member = saveUser("member@example.test");
        var group = groupService.createGroup(owner.getId(), "Home", null);
        addMember(group.getId(), member.getId());
        LocalDate dueDate = LocalDate.now(Clock.systemUTC()).minusDays(1);
        RecurringExpense schedule = recurringExpenseService.createRecurringExpense(
                owner.getId(),
                group.getId(),
                request(
                        owner.getId(),
                        dueDate,
                        ExpenseSplitType.CUSTOM,
                        List.of(
                                new ExpenseParticipantRequest(
                                        owner.getId(),
                                        new BigDecimal("60"),
                                        null
                                ),
                                new ExpenseParticipantRequest(
                                        member.getId(),
                                        new BigDecimal("40"),
                                        null
                                )
                        ),
                        RecurrenceFrequency.WEEKLY,
                        dueDate.plusWeeks(1)
                )
        );

        assertEquals(0, expenseRepository.count());
        assertEquals(2, recurringExpenseSplitRepository
                .findAllByRecurringExpenseIdOrderByUserIdAsc(schedule.getId()).size());

        Expense confirmed = recurringExpenseService.confirmOccurrence(
                member.getId(),
                group.getId(),
                schedule.getId(),
                dueDate
        );

        assertEquals(dueDate, confirmed.getExpenseDate());
        assertEquals(member.getId(), confirmed.getCreatedByUserId());
        assertEquals(2, expenseSplitRepository.findAllById_ExpenseId(confirmed.getId()).size());
        assertEquals(dueDate.plusWeeks(1), recurringExpenseRepository.findById(schedule.getId())
                .orElseThrow().getNextDueDate());
        assertThrows(IllegalStateException.class, () -> recurringExpenseService.confirmOccurrence(
                owner.getId(),
                group.getId(),
                schedule.getId(),
                dueDate.plusWeeks(1)
        ));
        assertThrows(IllegalStateException.class, () -> recurringExpenseService.confirmOccurrence(
                owner.getId(),
                group.getId(),
                schedule.getId(),
                dueDate
        ));
        assertEquals(1, expenseRepository.count());
    }

    @Test
    void monthlyScheduleKeepsItsOriginalDayAndCompletesAfterInclusiveEndDate() {
        User owner = saveUser("owner@example.test");
        var group = groupService.createGroup(owner.getId(), "Home", null);
        LocalDate startDate = LocalDate.of(LocalDate.now(Clock.systemUTC()).getYear() - 1, 1, 31);
        LocalDate endDate = startDate.plusMonths(1).withDayOfMonth(28);
        RecurringExpense schedule = recurringExpenseService.createRecurringExpense(
                owner.getId(),
                group.getId(),
                request(
                        owner.getId(),
                        startDate,
                        ExpenseSplitType.EQUAL,
                        List.of(new ExpenseParticipantRequest(owner.getId(), null, null)),
                        RecurrenceFrequency.MONTHLY,
                        endDate
                )
        );

        recurringExpenseService.confirmOccurrence(owner.getId(), group.getId(), schedule.getId(), startDate);
        assertEquals(endDate, recurringExpenseRepository.findById(schedule.getId())
                .orElseThrow().getNextDueDate());
        recurringExpenseService.confirmOccurrence(owner.getId(), group.getId(), schedule.getId(), endDate);

        RecurringExpense completed = recurringExpenseRepository.findById(schedule.getId()).orElseThrow();
        assertEquals(RecurringExpenseStatus.COMPLETED, completed.getStatus());
        assertEquals(startDate.plusMonths(2), completed.getNextDueDate());
        assertTrue(recurringExpenseService.getActiveRecurringExpenses(group.getId(), owner.getId()).isEmpty());
        assertEquals(2, expenseRepository.count());
    }

    @Test
    void membersMaySkipButOnlyScheduleCreatorOrManagerMayCancel() {
        User owner = saveUser("owner@example.test");
        User member = saveUser("member@example.test");
        User outsider = saveUser("outsider@example.test");
        var group = groupService.createGroup(owner.getId(), "Home", null);
        addMember(group.getId(), member.getId());
        LocalDate dueDate = LocalDate.now(Clock.systemUTC()).minusDays(1);
        RecurringExpense schedule = recurringExpenseService.createRecurringExpense(
                owner.getId(),
                group.getId(),
                request(
                        owner.getId(),
                        dueDate,
                        ExpenseSplitType.EQUAL,
                        List.of(new ExpenseParticipantRequest(owner.getId(), null, null)),
                        RecurrenceFrequency.WEEKLY,
                        null
                )
        );

        assertThrows(AccessDeniedException.class, () -> recurringExpenseService.cancelRecurringExpense(
                member.getId(),
                group.getId(),
                schedule.getId()
        ));
        assertThrows(AccessDeniedException.class, () -> recurringExpenseService.skipOccurrence(
                outsider.getId(),
                group.getId(),
                schedule.getId(),
                dueDate
        ));
        RecurringExpense skipped = recurringExpenseService.skipOccurrence(
                member.getId(),
                group.getId(),
                schedule.getId(),
                dueDate
        );
        assertEquals(dueDate.plusWeeks(1), skipped.getNextDueDate());
        assertEquals(0, expenseRepository.count());

        recurringExpenseService.cancelRecurringExpense(owner.getId(), group.getId(), schedule.getId());
        assertEquals(RecurringExpenseStatus.CANCELLED, recurringExpenseRepository.findById(schedule.getId())
                .orElseThrow().getStatus());
        assertFalse(recurringExpenseService.getActiveRecurringExpenses(group.getId(), owner.getId())
                .stream().anyMatch(active -> active.getId().equals(schedule.getId())));
    }

    @Test
    void rejectsEndDateBeforeStartDate() {
        User owner = saveUser("owner@example.test");
        var group = groupService.createGroup(owner.getId(), "Home", null);
        LocalDate startDate = LocalDate.now(Clock.systemUTC());

        assertThrows(IllegalArgumentException.class, () -> recurringExpenseService.createRecurringExpense(
                owner.getId(),
                group.getId(),
                request(
                        owner.getId(),
                        startDate,
                        ExpenseSplitType.EQUAL,
                        List.of(new ExpenseParticipantRequest(owner.getId(), null, null)),
                        RecurrenceFrequency.MONTHLY,
                        startDate.minusDays(1)
                )
        ));
        assertEquals(0, recurringExpenseRepository.count());
    }

    @Test
    void updatesScheduleDetailsAndSplitsWithoutChangingItsNextDueDateOrCreatingExpense() {
        User owner = saveUser("owner@example.test");
        User member = saveUser("member@example.test");
        var group = groupService.createGroup(owner.getId(), "Home", null);
        addMember(group.getId(), member.getId());
        LocalDate startDate = LocalDate.now(Clock.systemUTC()).plusDays(2);
        RecurringExpense schedule = recurringExpenseService.createRecurringExpense(
                owner.getId(),
                group.getId(),
                request(
                        owner.getId(),
                        startDate,
                        ExpenseSplitType.CUSTOM,
                        List.of(
                                new ExpenseParticipantRequest(owner.getId(), new BigDecimal("60"), null),
                                new ExpenseParticipantRequest(member.getId(), new BigDecimal("40"), null)
                        ),
                        RecurrenceFrequency.WEEKLY,
                        null
                )
        );
        LocalDate nextDueDate = schedule.getNextDueDate();
        CreateRecurringExpenseRequest update = new CreateRecurringExpenseRequest(
                new ExpenseRequest(
                        owner.getId(),
                        "Updated rent",
                        "Housing",
                        new BigDecimal("150"),
                        "USD",
                        ExpenseSplitType.CUSTOM,
                        startDate,
                        List.of(
                                new ExpenseParticipantRequest(owner.getId(), new BigDecimal("90"), null),
                                new ExpenseParticipantRequest(member.getId(), new BigDecimal("60"), null)
                        )
                ),
                RecurrenceFrequency.MONTHLY,
                null
        );

        RecurringExpense updated = recurringExpenseService.updateRecurringExpense(
                owner.getId(),
                group.getId(),
                schedule.getId(),
                update
        );

        assertEquals("Updated rent", updated.getDescription());
        assertEquals(new BigDecimal("150.0000"), updated.getAmount());
        assertEquals(RecurrenceFrequency.MONTHLY, updated.getFrequency());
        assertEquals(startDate, updated.getStartDate());
        assertEquals(nextDueDate, updated.getNextDueDate());
        assertEquals(List.of(new BigDecimal("90.0000"), new BigDecimal("60.0000")),
                recurringExpenseSplitRepository
                        .findAllByRecurringExpenseIdOrderByUserIdAsc(schedule.getId())
                        .stream()
                        .map(split -> split.getShareAmount())
                        .toList());
        assertEquals(0, expenseRepository.count());
    }

    @Test
    void onlyScheduleCreatorOrGroupManagerMayUpdateSchedule() {
        User owner = saveUser("owner@example.test");
        User member = saveUser("member@example.test");
        var group = groupService.createGroup(owner.getId(), "Home", null);
        addMember(group.getId(), member.getId());
        LocalDate startDate = LocalDate.now(Clock.systemUTC()).plusDays(2);
        RecurringExpense schedule = recurringExpenseService.createRecurringExpense(
                owner.getId(),
                group.getId(),
                request(
                        owner.getId(),
                        startDate,
                        ExpenseSplitType.EQUAL,
                        List.of(new ExpenseParticipantRequest(owner.getId(), null, null)),
                        RecurrenceFrequency.WEEKLY,
                        null
                )
        );

        assertThrows(AccessDeniedException.class, () -> recurringExpenseService.updateRecurringExpense(
                member.getId(),
                group.getId(),
                schedule.getId(),
                request(
                        owner.getId(),
                        startDate,
                        ExpenseSplitType.EQUAL,
                        List.of(new ExpenseParticipantRequest(owner.getId(), null, null)),
                        RecurrenceFrequency.MONTHLY,
                        null
                )
        ));
        assertEquals(RecurrenceFrequency.WEEKLY, recurringExpenseRepository.findById(schedule.getId())
                .orElseThrow().getFrequency());
    }

    private CreateRecurringExpenseRequest request(
            Long payerId,
            LocalDate startDate,
            ExpenseSplitType splitType,
            List<ExpenseParticipantRequest> participants,
            RecurrenceFrequency frequency,
            LocalDate endDate
    ) {
        return new CreateRecurringExpenseRequest(
                new ExpenseRequest(
                        payerId,
                        "Rent",
                        "Housing",
                        new BigDecimal("100"),
                        "USD",
                        splitType,
                        startDate,
                        participants
                ),
                frequency,
                endDate
        );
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
