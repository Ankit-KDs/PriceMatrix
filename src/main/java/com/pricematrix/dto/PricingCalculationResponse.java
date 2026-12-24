package com.pricematrix.dto;

import java.math.BigDecimal;
import java.util.List;

public record PricingCalculationResponse(
        BigDecimal baseSubtotal,
        List<AppliedRuleResponse> appliedRules,
        BigDecimal totalDiscount,
        BigDecimal finalPayableAmount,
        CouponStatus couponStatus,
        String message
) {
}
