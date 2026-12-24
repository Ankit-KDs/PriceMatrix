package com.pricematrix.dto;

import java.math.BigDecimal;

public record AppliedRuleResponse(
        String ruleCode,
        String ruleType,
        BigDecimal requestedDiscount,
        BigDecimal appliedDiscount,
        BigDecimal trimmedAmount,
        String description
) {
}
