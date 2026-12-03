package com.fairsplit.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

final class FinancialValues {

    static final int AMOUNT_SCALE = 4;

    private FinancialValues() {
    }

    static BigDecimal normalizeAmount(BigDecimal amount, String fieldName) {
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

    static String normalizeCurrency(String currency) {
        String normalized = currency == null ? "USD" : currency.toUpperCase(Locale.ROOT);
        if (!normalized.matches("[A-Z]{3}")) {
            throw new IllegalArgumentException("Currency must be a three-letter currency code.");
        }
        return normalized;
    }
}
