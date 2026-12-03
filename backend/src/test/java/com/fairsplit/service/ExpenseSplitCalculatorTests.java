package com.fairsplit.service;

import com.fairsplit.domain.enums.ExpenseSplitType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ExpenseSplitCalculatorTests {

    private final ExpenseSplitCalculator calculator = new ExpenseSplitCalculator();

    @Test
    void equalSplitAssignsFourDecimalRemainderToLowestUserId() {
        ExpenseSplitCalculator.Calculation calculation = calculator.calculate(
                new BigDecimal("10.0000"),
                ExpenseSplitType.EQUAL,
                List.of(
                        new ExpenseParticipantInput(3L, null, null),
                        new ExpenseParticipantInput(1L, null, null),
                        new ExpenseParticipantInput(2L, null, null)
                )
        );

        assertEquals(List.of(1L, 2L, 3L), calculation.shares().stream()
                .map(ExpenseSplitCalculator.CalculatedShare::userId)
                .toList());
        assertEquals(new BigDecimal("3.3334"), calculation.shares().get(0).amount());
        assertEquals(new BigDecimal("3.3333"), calculation.shares().get(1).amount());
        assertEquals(new BigDecimal("3.3333"), calculation.shares().get(2).amount());
        assertEquals(new BigDecimal("10.0000"), calculation.shares().stream()
                .map(ExpenseSplitCalculator.CalculatedShare::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add));
    }

    @Test
    void percentageSplitPreservesTotalAndUsesLowestIdForRemainder() {
        ExpenseSplitCalculator.Calculation calculation = calculator.calculate(
                new BigDecimal("0.0001"),
                ExpenseSplitType.PERCENTAGE,
                List.of(
                        new ExpenseParticipantInput(2L, null, new BigDecimal("33.333333")),
                        new ExpenseParticipantInput(1L, null, new BigDecimal("33.333333")),
                        new ExpenseParticipantInput(3L, null, new BigDecimal("33.333334"))
                )
        );

        assertEquals(new BigDecimal("0.0001"), calculation.shares().get(0).amount());
        assertEquals(BigDecimal.ZERO.setScale(4), calculation.shares().get(1).amount());
        assertEquals(BigDecimal.ZERO.setScale(4), calculation.shares().get(2).amount());
    }

    @Test
    void customSharesMustSumExactlyToExpenseTotal() {
        assertThrows(IllegalArgumentException.class, () -> calculator.calculate(
                new BigDecimal("12.0000"),
                ExpenseSplitType.CUSTOM,
                List.of(
                        new ExpenseParticipantInput(1L, new BigDecimal("5.0000"), null),
                        new ExpenseParticipantInput(2L, new BigDecimal("6.9999"), null)
                )
        ));
    }

    @Test
    void customSplitPreservesExactFourDecimalShares() {
        ExpenseSplitCalculator.Calculation calculation = calculator.calculate(
                new BigDecimal("12.0000"),
                ExpenseSplitType.CUSTOM,
                List.of(
                        new ExpenseParticipantInput(1L, new BigDecimal("5.1250"), null),
                        new ExpenseParticipantInput(2L, new BigDecimal("6.8750"), null)
                )
        );

        assertEquals(new BigDecimal("5.1250"), calculation.shares().get(0).amount());
        assertEquals(new BigDecimal("6.8750"), calculation.shares().get(1).amount());
    }

    @Test
    void percentagesMustSumExactlyToOneHundredAtSixDecimalPlaces() {
        assertThrows(IllegalArgumentException.class, () -> calculator.calculate(
                new BigDecimal("10.0000"),
                ExpenseSplitType.PERCENTAGE,
                List.of(
                        new ExpenseParticipantInput(1L, null, new BigDecimal("50.000000")),
                        new ExpenseParticipantInput(2L, null, new BigDecimal("49.999999"))
                )
        ));
    }
}
