package com.fairsplit.service;

import java.math.BigDecimal;

public record MemberBalance(Long userId, String currency, BigDecimal netBalance) {
}
