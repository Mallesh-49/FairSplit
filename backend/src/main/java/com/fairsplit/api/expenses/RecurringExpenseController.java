package com.fairsplit.api.expenses;

import com.fairsplit.api.common.AuthenticatedUser;
import com.fairsplit.domain.Expense;
import com.fairsplit.domain.RecurringExpense;
import com.fairsplit.repository.ExpenseSplitRepository;
import com.fairsplit.repository.RecurringExpenseSplitRepository;
import com.fairsplit.service.RecurringExpenseService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/groups/{groupId}/recurring-expenses")
public class RecurringExpenseController {

    private final RecurringExpenseService recurringExpenseService;
    private final ExpenseSplitRepository expenseSplitRepository;
    private final RecurringExpenseSplitRepository recurringExpenseSplitRepository;

    public RecurringExpenseController(
            RecurringExpenseService recurringExpenseService,
            ExpenseSplitRepository expenseSplitRepository,
            RecurringExpenseSplitRepository recurringExpenseSplitRepository
    ) {
        this.recurringExpenseService = recurringExpenseService;
        this.expenseSplitRepository = expenseSplitRepository;
        this.recurringExpenseSplitRepository = recurringExpenseSplitRepository;
    }

    @GetMapping
    public List<RecurringExpenseResponse> getRecurringExpenses(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long groupId
    ) {
        return recurringExpenseService.getActiveRecurringExpenses(
                        groupId,
                        AuthenticatedUser.id(jwt)
                ).stream()
                        .map(this::toResponse)
                .toList();
    }

    @PostMapping
    public ResponseEntity<RecurringExpenseResponse> createRecurringExpense(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long groupId,
            @Valid @RequestBody CreateRecurringExpenseRequest request
    ) {
        RecurringExpense recurringExpense = recurringExpenseService.createRecurringExpense(
                AuthenticatedUser.id(jwt),
                groupId,
                request
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(toResponse(recurringExpense));
    }

    @PutMapping("/{recurringExpenseId}")
    public RecurringExpenseResponse updateRecurringExpense(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long groupId,
            @PathVariable Long recurringExpenseId,
            @Valid @RequestBody CreateRecurringExpenseRequest request
    ) {
        return toResponse(recurringExpenseService.updateRecurringExpense(
                AuthenticatedUser.id(jwt),
                groupId,
                recurringExpenseId,
                request
        ));
    }

    @PostMapping("/{recurringExpenseId}/confirm")
    public ResponseEntity<ExpenseResponse> confirmOccurrence(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long groupId,
            @PathVariable Long recurringExpenseId,
            @Valid @RequestBody RecurringOccurrenceRequest request
    ) {
        Expense expense = recurringExpenseService.confirmOccurrence(
                AuthenticatedUser.id(jwt),
                groupId,
                recurringExpenseId,
                request.expectedDueDate()
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(ExpenseResponse.from(
                expense,
                expenseSplitRepository.findAllById_ExpenseId(expense.getId())
        ));
    }

    @PostMapping("/{recurringExpenseId}/skip")
    public RecurringExpenseResponse skipOccurrence(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long groupId,
            @PathVariable Long recurringExpenseId,
            @Valid @RequestBody RecurringOccurrenceRequest request
    ) {
        return toResponse(recurringExpenseService.skipOccurrence(
                AuthenticatedUser.id(jwt),
                groupId,
                recurringExpenseId,
                request.expectedDueDate()
        ));
    }

    private RecurringExpenseResponse toResponse(RecurringExpense recurringExpense) {
        return RecurringExpenseResponse.from(
                recurringExpense,
                recurringExpenseSplitRepository.findAllByRecurringExpenseIdOrderByUserIdAsc(
                        recurringExpense.getId()
                )
        );
    }

    @DeleteMapping("/{recurringExpenseId}")
    public ResponseEntity<Void> cancelRecurringExpense(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long groupId,
            @PathVariable Long recurringExpenseId
    ) {
        recurringExpenseService.cancelRecurringExpense(
                AuthenticatedUser.id(jwt),
                groupId,
                recurringExpenseId
        );
        return ResponseEntity.noContent().build();
    }
}
