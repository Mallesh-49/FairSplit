package com.fairsplit.service;

import com.fairsplit.domain.enums.ExpenseSplitType;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

@Component
public class ExpenseSplitCalculator {

    private static final int AMOUNT_SCALE = 4;
    private static final int PERCENTAGE_SCALE = 6;
    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");

    public Calculation calculate(
            BigDecimal total,
            ExpenseSplitType splitType,
            List<ExpenseParticipantInput> participants
    ) {
        BigDecimal normalizedTotal = normalizeAmount(total, "Expense amount");
        if (normalizedTotal.signum() <= 0) {
            throw new IllegalArgumentException("Expense amount must be positive.");
        }
        if (splitType == null) {
            throw new IllegalArgumentException("Split type is required.");
        }
        if (participants == null || participants.isEmpty()) {
            throw new IllegalArgumentException("At least one split participant is required.");
        }

        List<ExpenseParticipantInput> ordered = participants.stream()
                .peek(participant -> {
                    if (participant == null || participant.userId() == null || participant.userId() <= 0) {
                        throw new IllegalArgumentException("Each participant must have a valid user ID.");
                    }
                })
                .sorted(Comparator.comparing(ExpenseParticipantInput::userId))
                .toList();
        Set<Long> userIds = new HashSet<>();
        for (ExpenseParticipantInput participant : ordered) {
            if (!userIds.add(participant.userId())) {
                throw new IllegalArgumentException("A user may appear only once in an expense split.");
            }
        }

        List<CalculatedShare> shares = switch (splitType) {
            case EQUAL -> calculateEqual(normalizedTotal, ordered);
            case CUSTOM -> calculateCustom(normalizedTotal, ordered);
            case PERCENTAGE -> calculatePercentage(normalizedTotal, ordered);
        };
        return new Calculation(normalizedTotal, shares);
    }

    private List<CalculatedShare> calculateEqual(
            BigDecimal total,
            List<ExpenseParticipantInput> participants
    ) {
        for (ExpenseParticipantInput participant : participants) {
            if (participant.shareAmount() != null || participant.sharePercentage() != null) {
                throw new IllegalArgumentException("Equal splits must not include custom amounts or percentages.");
            }
        }

        BigDecimal baseShare = total.divide(
                BigDecimal.valueOf(participants.size()),
                AMOUNT_SCALE,
                RoundingMode.DOWN
        );
        BigDecimal remainder = total.subtract(baseShare.multiply(BigDecimal.valueOf(participants.size())));
        List<CalculatedShare> shares = new ArrayList<>(participants.size());
        for (int index = 0; index < participants.size(); index++) {
            BigDecimal amount = index == 0 ? baseShare.add(remainder) : baseShare;
            shares.add(new CalculatedShare(participants.get(index).userId(), amount, null));
        }
        return List.copyOf(shares);
    }

    private List<CalculatedShare> calculateCustom(
            BigDecimal total,
            List<ExpenseParticipantInput> participants
    ) {
        List<CalculatedShare> shares = new ArrayList<>(participants.size());
        BigDecimal sum = BigDecimal.ZERO;
        for (ExpenseParticipantInput participant : participants) {
            if (participant.shareAmount() == null || participant.sharePercentage() != null) {
                throw new IllegalArgumentException("Custom splits require amounts and must not include percentages.");
            }
            BigDecimal amount = normalizeAmount(participant.shareAmount(), "Custom share");
            if (amount.signum() < 0) {
                throw new IllegalArgumentException("Custom shares cannot be negative.");
            }
            sum = sum.add(amount);
            shares.add(new CalculatedShare(participant.userId(), amount, null));
        }
        if (sum.compareTo(total) != 0) {
            throw new IllegalArgumentException("Custom shares must sum exactly to the expense amount.");
        }
        return List.copyOf(shares);
    }

    private List<CalculatedShare> calculatePercentage(
            BigDecimal total,
            List<ExpenseParticipantInput> participants
    ) {
        List<CalculatedShare> shares = new ArrayList<>(participants.size());
        BigDecimal percentageTotal = BigDecimal.ZERO;
        BigDecimal allocated = BigDecimal.ZERO;
        for (ExpenseParticipantInput participant : participants) {
            if (participant.sharePercentage() == null || participant.shareAmount() != null) {
                throw new IllegalArgumentException(
                        "Percentage splits require percentages and must not include custom amounts."
                );
            }
            BigDecimal percentage = normalizePercentage(participant.sharePercentage());
            if (percentage.signum() < 0 || percentage.compareTo(ONE_HUNDRED) > 0) {
                throw new IllegalArgumentException("Percentages must be between 0 and 100.");
            }
            percentageTotal = percentageTotal.add(percentage);
            BigDecimal amount = total.multiply(percentage)
                    .divide(ONE_HUNDRED, AMOUNT_SCALE, RoundingMode.DOWN);
            allocated = allocated.add(amount);
            shares.add(new CalculatedShare(participant.userId(), amount, percentage));
        }
        if (percentageTotal.compareTo(ONE_HUNDRED.setScale(PERCENTAGE_SCALE)) != 0) {
            throw new IllegalArgumentException("Split percentages must sum exactly to 100.000000.");
        }

        BigDecimal remainder = total.subtract(allocated);
        if (remainder.signum() != 0) {
            CalculatedShare first = shares.get(0);
            shares.set(0, new CalculatedShare(
                    first.userId(),
                    first.amount().add(remainder),
                    first.percentage()
            ));
        }
        return List.copyOf(shares);
    }

    private BigDecimal normalizeAmount(BigDecimal amount, String fieldName) {
        if (amount == null) {
            throw new IllegalArgumentException(fieldName + " is required.");
        }
        try {
            BigDecimal normalized = amount.setScale(AMOUNT_SCALE, RoundingMode.UNNECESSARY);
            if (normalized.precision() > 19) {
                throw new IllegalArgumentException(fieldName + " exceeds the supported precision.");
            }
            return normalized;
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException(fieldName + " supports at most 4 decimal places.", exception);
        }
    }

    private BigDecimal normalizePercentage(BigDecimal percentage) {
        try {
            return percentage.setScale(PERCENTAGE_SCALE, RoundingMode.UNNECESSARY);
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException("Percentages support at most 6 decimal places.", exception);
        }
    }

    public record CalculatedShare(Long userId, BigDecimal amount, BigDecimal percentage) {
    }

    public record Calculation(BigDecimal total, List<CalculatedShare> shares) {
    }
}
