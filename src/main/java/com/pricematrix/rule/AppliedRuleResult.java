package com.pricematrix.rule;

import java.math.BigDecimal;

/**
 * Tracks a single discount step executed by a {@link PricingRule}, including any
 * later trimming performed by {@link MaxDiscountCapRule}.
 */
public final class AppliedRuleResult {

    private final String ruleCode;
    private final String ruleType;
    private final BigDecimal requestedDiscount;
    private BigDecimal appliedDiscount;
    private BigDecimal trimmedAmount;
    private String description;

    public AppliedRuleResult(
            String ruleCode,
            String ruleType,
            BigDecimal requestedDiscount,
            String description
    ) {
        BigDecimal scaled = MoneyUtils.scale(requestedDiscount);
        this.ruleCode = ruleCode;
        this.ruleType = ruleType;
        this.requestedDiscount = scaled;
        this.appliedDiscount = scaled;
        this.trimmedAmount = MoneyUtils.ZERO;
        this.description = description;
    }

    public void trimBy(BigDecimal amount) {
        BigDecimal trim = MoneyUtils.min(MoneyUtils.scale(amount), this.appliedDiscount);
        if (MoneyUtils.isPositive(trim)) {
            this.appliedDiscount = MoneyUtils.scale(this.appliedDiscount.subtract(trim));
            this.trimmedAmount = MoneyUtils.scale(this.trimmedAmount.add(trim));
        }
    }

    public void appendDescription(String note) {
        this.description = this.description + " " + note;
    }

    public String getRuleCode() {
        return ruleCode;
    }

    public String getRuleType() {
        return ruleType;
    }

    public BigDecimal getRequestedDiscount() {
        return requestedDiscount;
    }

    public BigDecimal getAppliedDiscount() {
        return appliedDiscount;
    }

    public BigDecimal getTrimmedAmount() {
        return trimmedAmount;
    }

    public String getDescription() {
        return description;
    }
}
