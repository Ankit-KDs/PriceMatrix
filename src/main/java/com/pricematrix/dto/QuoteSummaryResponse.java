package com.pricematrix.dto;

import com.pricematrix.model.CustomerTier;
import com.pricematrix.model.PriceQuote;
import com.pricematrix.model.QuoteStatus;
import java.math.BigDecimal;
import java.time.Instant;

public record QuoteSummaryResponse(
        Long id,
        String orderReference,
        String customerId,
        CustomerTier customerTier,
        int quantity,
        BigDecimal unitPrice,
        BigDecimal baseSubtotal,
        BigDecimal totalDiscount,
        BigDecimal finalPayableAmount,
        String couponCode,
        boolean couponConsumed,
        String couponNote,
        QuoteStatus status,
        Instant createdAt
) {
    public static QuoteSummaryResponse from(PriceQuote quote) {
        return new QuoteSummaryResponse(
                quote.getId(),
                quote.getOrderReference(),
                quote.getCustomerId(),
                quote.getCustomerTier(),
                quote.getQuantity(),
                quote.getUnitPrice(),
                quote.getBaseSubtotal(),
                quote.getTotalDiscount(),
                quote.getFinalPayableAmount(),
                quote.getCouponCode(),
                quote.isCouponConsumed(),
                quote.getCouponNote(),
                quote.getStatus(),
                quote.getCreatedAt()
        );
    }
}
