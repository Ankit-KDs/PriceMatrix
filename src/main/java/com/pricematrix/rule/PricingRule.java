package com.pricematrix.rule;

/**
 * Strategy interface for commercial pricing rules executed sequentially by PricingEngineService.
 * Implementations are ordered by {@link #order()} (lower runs first).
 */
public interface PricingRule {

    int BULK_ORDER = 10;
    int CUSTOMER_TIER_ORDER = 20;
    int COUPON_ORDER = 30;
    int MAX_CAP_ORDER = 40;

    int order();

    void apply(PricingContext context);
}
