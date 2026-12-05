package com.fairsplit.api.expenses;

import com.fairsplit.api.common.AuthenticatedUser;
import com.fairsplit.domain.Expense;
import com.fairsplit.domain.ExpenseSplit;
import com.fairsplit.repository.ExpenseSplitRepository;
import com.fairsplit.service.ExpenseService;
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
import java.util.Map;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/groups/{groupId}/expenses")
public class ExpenseController {

    private final ExpenseService expenseService;
    private final ExpenseSplitRepository expenseSplitRepository;

    public ExpenseController(
            ExpenseService expenseService,
            ExpenseSplitRepository expenseSplitRepository
    ) {
        this.expenseService = expenseService;
        this.expenseSplitRepository = expenseSplitRepository;
    }

    @PostMapping
    public ResponseEntity<ExpenseResponse> createExpense(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long groupId,
            @Valid @RequestBody ExpenseRequest request
    ) {
        Expense expense = expenseService.createExpense(
                AuthenticatedUser.id(jwt),
                request.toCommand(groupId)
        );
        return ResponseEntity.status(HttpStatus.CREATED).body(ExpenseResponse.from(
                expense,
                expenseSplitRepository.findAllById_ExpenseId(expense.getId())
        ));
    }

    @PutMapping("/{expenseId}")
    public ExpenseResponse updateExpense(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long groupId,
            @PathVariable Long expenseId,
            @Valid @RequestBody ExpenseRequest request
    ) {
        Expense expense = expenseService.updateExpense(
                AuthenticatedUser.id(jwt),
                groupId,
                expenseId,
                request.toCommand(groupId)
        );
        return ExpenseResponse.from(
                expense,
                expenseSplitRepository.findAllById_ExpenseId(expense.getId())
        );
    }

    @DeleteMapping("/{expenseId}")
    public ResponseEntity<Void> deleteExpense(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long groupId,
            @PathVariable Long expenseId
    ) {
        expenseService.deleteExpense(AuthenticatedUser.id(jwt), groupId, expenseId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping
    public List<ExpenseResponse> getExpenses(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable Long groupId
    ) {
        List<Expense> expenses = expenseService.getActiveExpensesForMember(
                groupId,
                AuthenticatedUser.id(jwt)
        );
        Map<Long, List<ExpenseSplit>> splitsByExpenseId = expenseSplitRepository
                .findAllByGroupId(groupId).stream()
                .collect(Collectors.groupingBy(split -> split.getId().getExpenseId()));
        return expenses.stream()
                .map(expense -> ExpenseResponse.from(
                        expense,
                        splitsByExpenseId.getOrDefault(expense.getId(), List.of())
                ))
                .toList();
    }
}
