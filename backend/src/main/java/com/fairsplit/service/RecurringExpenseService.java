package com.fairsplit.service;

import com.fairsplit.api.expenses.CreateRecurringExpenseRequest;
import com.fairsplit.domain.Expense;
import com.fairsplit.domain.GroupMember;
import com.fairsplit.domain.GroupMemberId;
import com.fairsplit.domain.RecurringExpense;
import com.fairsplit.domain.RecurringExpenseSplit;
import com.fairsplit.domain.enums.ExpenseSplitType;
import com.fairsplit.domain.enums.GroupRole;
import com.fairsplit.domain.enums.GroupActivityType;
import com.fairsplit.domain.enums.RecurrenceFrequency;
import com.fairsplit.domain.enums.RecurringExpenseStatus;
import com.fairsplit.repository.GroupMemberRepository;
import com.fairsplit.repository.RecurringExpenseRepository;
import com.fairsplit.repository.RecurringExpenseSplitRepository;
import jakarta.persistence.EntityNotFoundException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;

@Service
public class RecurringExpenseService {

    private final RecurringExpenseRepository recurringExpenseRepository;
    private final RecurringExpenseSplitRepository recurringExpenseSplitRepository;
    private final GroupMemberRepository groupMemberRepository;
    private final GroupService groupService;
    private final ExpenseService expenseService;
    private final ExpenseSplitCalculator splitCalculator;
    private final GroupActivityService groupActivityService;

    public RecurringExpenseService(
            RecurringExpenseRepository recurringExpenseRepository,
            RecurringExpenseSplitRepository recurringExpenseSplitRepository,
            GroupMemberRepository groupMemberRepository,
            GroupService groupService,
            ExpenseService expenseService,
            ExpenseSplitCalculator splitCalculator,
            GroupActivityService groupActivityService
    ) {
        this.recurringExpenseRepository = recurringExpenseRepository;
        this.recurringExpenseSplitRepository = recurringExpenseSplitRepository;
        this.groupMemberRepository = groupMemberRepository;
        this.groupService = groupService;
        this.expenseService = expenseService;
        this.splitCalculator = splitCalculator;
        this.groupActivityService = groupActivityService;
    }

    @Transactional
    public RecurringExpense createRecurringExpense(
            Long actorUserId,
            Long groupId,
            CreateRecurringExpenseRequest request
    ) {
        if (request == null || request.template() == null || request.frequency() == null) {
            throw new IllegalArgumentException("Recurring expense details are required.");
        }
        CreateExpenseCommand template = request.template().toCommand(groupId);
        expenseService.validateNewExpense(actorUserId, template);
        LocalDate startDate = template.expenseDate();
        if (request.endDate() != null && request.endDate().isBefore(startDate)) {
            throw new IllegalArgumentException("End date must be on or after the start date.");
        }

        ExpenseSplitCalculator.Calculation calculation = splitCalculator.calculate(
                template.amount(),
                template.splitType(),
                template.participants()
        );
        RecurringExpense recurringExpense = new RecurringExpense();
        recurringExpense.setGroupId(groupId);
        recurringExpense.setCreatedByUserId(actorUserId);
        recurringExpense.setPaidByUserId(template.paidByUserId());
        recurringExpense.setDescription(template.description());
        recurringExpense.setCategory(template.category());
        recurringExpense.setAmount(calculation.total());
        recurringExpense.setCurrency(FinancialValues.normalizeCurrency(template.currency()));
        recurringExpense.setSplitType(template.splitType());
        recurringExpense.setFrequency(request.frequency());
        recurringExpense.setStartDate(startDate);
        recurringExpense.setNextDueDate(startDate);
        recurringExpense.setEndDate(request.endDate());
        recurringExpense.setStatus(RecurringExpenseStatus.ACTIVE);
        RecurringExpense saved = recurringExpenseRepository.saveAndFlush(recurringExpense);
        saveSplits(saved, calculation);
        groupActivityService.record(
                groupId,
                actorUserId,
                GroupActivityType.RECURRING_EXPENSE_CREATED,
                "Scheduled " + saved.getDescription() + " (" + saved.getFrequency().name().toLowerCase() + ")"
        );
        return saved;
    }

    @Transactional
    public RecurringExpense updateRecurringExpense(
            Long actorUserId,
            Long groupId,
            Long recurringExpenseId,
            CreateRecurringExpenseRequest request
    ) {
        if (request == null || request.template() == null || request.frequency() == null) {
            throw new IllegalArgumentException("Recurring expense details are required.");
        }
        RecurringExpense recurringExpense = getActiveRecurringExpenseForUpdate(
                actorUserId,
                groupId,
                recurringExpenseId
        );
        requireScheduleManager(actorUserId, groupId, recurringExpense);

        CreateExpenseCommand template = request.template().toCommand(groupId);
        if (!recurringExpense.getStartDate().equals(template.expenseDate())) {
            throw new IllegalArgumentException("The schedule start date cannot be changed.");
        }
        if (request.endDate() != null
                && (request.endDate().isBefore(recurringExpense.getStartDate())
                || request.endDate().isBefore(recurringExpense.getNextDueDate()))) {
            throw new IllegalArgumentException("End date must include the next scheduled occurrence.");
        }
        expenseService.validateNewExpense(actorUserId, template);
        ExpenseSplitCalculator.Calculation calculation = splitCalculator.calculate(
                template.amount(),
                template.splitType(),
                template.participants()
        );

        recurringExpense.setPaidByUserId(template.paidByUserId());
        recurringExpense.setDescription(template.description());
        recurringExpense.setCategory(template.category());
        recurringExpense.setAmount(calculation.total());
        recurringExpense.setCurrency(FinancialValues.normalizeCurrency(template.currency()));
        recurringExpense.setSplitType(template.splitType());
        recurringExpense.setFrequency(request.frequency());
        recurringExpense.setEndDate(request.endDate());

        recurringExpenseSplitRepository.deleteAll(
                recurringExpenseSplitRepository.findAllByRecurringExpenseIdOrderByUserIdAsc(
                        recurringExpenseId
                )
        );
        recurringExpenseSplitRepository.flush();
        saveSplits(recurringExpense, calculation);
        groupActivityService.record(
                groupId,
                actorUserId,
                GroupActivityType.RECURRING_EXPENSE_UPDATED,
                "Updated scheduled expense " + recurringExpense.getDescription()
        );
        return recurringExpense;
    }

    @Transactional(readOnly = true)
    public List<RecurringExpense> getActiveRecurringExpenses(Long groupId, Long actorUserId) {
        groupService.getGroupForActiveMember(groupId, actorUserId);
        return recurringExpenseRepository.findAllByGroupIdAndStatusOrderByNextDueDateAsc(
                groupId,
                RecurringExpenseStatus.ACTIVE
        );
    }

    @Transactional
    public Expense confirmOccurrence(
            Long actorUserId,
            Long groupId,
            Long recurringExpenseId,
            LocalDate expectedDueDate
    ) {
        RecurringExpense recurringExpense = getActiveRecurringExpenseForUpdate(
                actorUserId,
                groupId,
                recurringExpenseId
        );
        validateDueOccurrence(recurringExpense, expectedDueDate);

        List<ExpenseParticipantInput> participants =
                recurringExpenseSplitRepository.findAllByRecurringExpenseIdOrderByUserIdAsc(
                        recurringExpenseId
                ).stream()
                        .map(split -> new ExpenseParticipantInput(
                                split.getUserId(),
                                recurringExpense.getSplitType() == ExpenseSplitType.CUSTOM
                                        ? split.getShareAmount()
                                        : null,
                                recurringExpense.getSplitType() == ExpenseSplitType.PERCENTAGE
                                        ? split.getSharePercentage()
                                        : null
                        ))
                        .toList();
        Expense expense = expenseService.createExpense(actorUserId, new CreateExpenseCommand(
                groupId,
                recurringExpense.getPaidByUserId(),
                recurringExpense.getDescription(),
                recurringExpense.getCategory(),
                recurringExpense.getAmount(),
                recurringExpense.getCurrency(),
                recurringExpense.getSplitType(),
                recurringExpense.getNextDueDate(),
                participants
        ));
        advance(recurringExpense);
        groupActivityService.record(
                groupId,
                actorUserId,
                GroupActivityType.RECURRING_EXPENSE_CONFIRMED,
                "Confirmed scheduled expense " + recurringExpense.getDescription()
        );
        return expense;
    }

    @Transactional
    public RecurringExpense skipOccurrence(
            Long actorUserId,
            Long groupId,
            Long recurringExpenseId,
            LocalDate expectedDueDate
    ) {
        RecurringExpense recurringExpense = getActiveRecurringExpenseForUpdate(
                actorUserId,
                groupId,
                recurringExpenseId
        );
        validateDueOccurrence(recurringExpense, expectedDueDate);
        advance(recurringExpense);
        groupActivityService.record(
                groupId,
                actorUserId,
                GroupActivityType.RECURRING_EXPENSE_SKIPPED,
                "Skipped scheduled expense " + recurringExpense.getDescription()
        );
        return recurringExpense;
    }

    @Transactional
    public void cancelRecurringExpense(Long actorUserId, Long groupId, Long recurringExpenseId) {
        RecurringExpense recurringExpense = getActiveRecurringExpenseForUpdate(
                actorUserId,
                groupId,
                recurringExpenseId
        );
        requireScheduleManager(actorUserId, groupId, recurringExpense);
        recurringExpense.setStatus(RecurringExpenseStatus.CANCELLED);
        groupActivityService.record(
                groupId,
                actorUserId,
                GroupActivityType.RECURRING_EXPENSE_CANCELLED,
                "Cancelled scheduled expense " + recurringExpense.getDescription()
        );
    }

    private RecurringExpense getActiveRecurringExpenseForUpdate(
            Long actorUserId,
            Long groupId,
            Long recurringExpenseId
    ) {
        groupService.getGroupForActiveMember(groupId, actorUserId);
        RecurringExpense recurringExpense = recurringExpenseRepository
                .findByIdAndGroupIdForUpdate(recurringExpenseId, groupId)
                .orElseThrow(() -> new EntityNotFoundException("Recurring expense was not found."));
        if (recurringExpense.getStatus() != RecurringExpenseStatus.ACTIVE) {
            throw new IllegalStateException("This recurring expense is no longer active.");
        }
        return recurringExpense;
    }

    private void saveSplits(
            RecurringExpense recurringExpense,
            ExpenseSplitCalculator.Calculation calculation
    ) {
        List<RecurringExpenseSplit> splits = calculation.shares().stream()
                .map(share -> {
                    RecurringExpenseSplit split = new RecurringExpenseSplit();
                    split.setRecurringExpenseId(recurringExpense.getId());
                    split.setGroupId(recurringExpense.getGroupId());
                    split.setUserId(share.userId());
                    split.setShareAmount(share.amount());
                    split.setSharePercentage(share.percentage());
                    return split;
                })
                .toList();
        recurringExpenseSplitRepository.saveAll(splits);
    }

    private void requireScheduleManager(Long actorUserId, Long groupId, RecurringExpense recurringExpense) {
        if (actorUserId.equals(recurringExpense.getCreatedByUserId())) {
            return;
        }
        GroupMember membership = groupMemberRepository.findById(
                new GroupMemberId(groupId, actorUserId)
        ).orElseThrow(() -> new AccessDeniedException("Active group membership is required."));
        if (membership.getRole() != GroupRole.OWNER && membership.getRole() != GroupRole.ADMIN) {
            throw new AccessDeniedException(
                    "Only the schedule creator, a group owner, or an admin may manage this schedule."
            );
        }
    }

    private void validateDueOccurrence(RecurringExpense recurringExpense, LocalDate expectedDueDate) {
        if (expectedDueDate == null || !expectedDueDate.equals(recurringExpense.getNextDueDate())) {
            throw new IllegalStateException("This occurrence has changed. Refresh the schedule and try again.");
        }
        if (recurringExpense.getNextDueDate().isAfter(LocalDate.now(Clock.systemUTC()))) {
            throw new IllegalStateException("This occurrence is not due yet.");
        }
    }

    private void advance(RecurringExpense recurringExpense) {
        LocalDate nextDueDate = switch (recurringExpense.getFrequency()) {
            case WEEKLY -> recurringExpense.getNextDueDate().plusWeeks(1);
            case MONTHLY -> nextMonthlyDate(recurringExpense);
        };
        recurringExpense.setNextDueDate(nextDueDate);
        if (recurringExpense.getEndDate() != null && nextDueDate.isAfter(recurringExpense.getEndDate())) {
            recurringExpense.setStatus(RecurringExpenseStatus.COMPLETED);
        }
    }

    private LocalDate nextMonthlyDate(RecurringExpense recurringExpense) {
        YearMonth nextMonth = YearMonth.from(recurringExpense.getNextDueDate()).plusMonths(1);
        int dayOfMonth = Math.min(recurringExpense.getStartDate().getDayOfMonth(), nextMonth.lengthOfMonth());
        return nextMonth.atDay(dayOfMonth);
    }
}
