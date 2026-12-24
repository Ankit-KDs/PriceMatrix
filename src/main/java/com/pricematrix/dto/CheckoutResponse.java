package com.pricematrix.dto;

import com.pricematrix.model.CustomerTier;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

public record CheckoutResponse(
        Long quoteId,
        String orderReference,
        String customerId,
        CustomerTier customerTier,
        int quantity,
        BigDecimal unitPrice,
        BigDecimal baseSubtotal,
        List<AppliedRuleResponse> appliedRules,
        BigDecimal totalDiscount,
        BigDecimal finalPayableAmount,
        String couponCode,
        boolean couponConsumed,
        CouponStatus couponStatus,
        String message,
        boolean replayed,
        Instant createdAt
) {
    public CheckoutResponse asReplayed() {
        return new CheckoutResponse(
                quoteId,
                orderReference,
                customerId,
                customerTier,
                quantity,
                unitPrice,
                baseSubtotal,
                appliedRules,
                totalDiscount,
                finalPayableAmount,
                couponCode,
                couponConsumed,
                couponStatus,
                message,
                true,
                createdAt
        );
    }
}
