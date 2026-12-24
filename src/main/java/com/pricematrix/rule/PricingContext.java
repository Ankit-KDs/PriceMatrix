package com.pricematrix.rule;

import com.pricematrix.model.Coupon;
import com.pricematrix.model.CustomerTier;
import com.pricematrix.model.PricingRuleConfig;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Mutable calculation context passed through the ordered chain of {@link PricingRule}s.
 * Never mutates persisted entities (e.g. Coupon.currentUses).
 */
public class PricingContext {

    private final int quantity;
    private final BigDecimal unitPrice;
    private final BigDecimal baseSubtotal;
    private final CustomerTier customerTier;
    private final Coupon coupon;
    private final List<PricingRuleConfig> ruleConfigs;
    private final Instant evaluatedAt;

    private final List<AppliedRuleResult> appliedRules = new ArrayList<>();
    private AppliedRuleResult couponResult;
    private boolean couponConsumable = false;
    private BigDecimal couponEffectiveDiscount = MoneyUtils.ZERO;
    private String couponNote;
    private BigDecimal capPercent;
    private BigDecimal capAmount;

    public PricingContext(
            int quantity,
            BigDecimal unitPrice,
            CustomerTier customerTier,
            Coupon coupon,
            List<PricingRuleConfig> ruleConfigs,
            Instant evaluatedAt
    ) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Quantity must be positive: " + quantity);
        }
        Objects.requireNonNull(unitPrice, "unitPrice must not be null");
        if (!MoneyUtils.isPositive(unitPrice)) {
            throw new IllegalArgumentException("unitPrice must be positive: " + unitPrice);
        }
        Objects.requireNonNull(customerTier, "customerTier must not be null");
        Objects.requireNonNull(ruleConfigs, "ruleConfigs must not be null");
        Objects.requireNonNull(evaluatedAt, "evaluatedAt must not be null");

        this.quantity = quantity;
        this.unitPrice = unitPrice;
        this.baseSubtotal = MoneyUtils.multiply(unitPrice, quantity);
        this.customerTier = customerTier;
        this.coupon = coupon;
        this.ruleConfigs = List.copyOf(ruleConfigs);
        this.evaluatedAt = evaluatedAt;
    }

    public void addDiscount(AppliedRuleResult result) {
        Objects.requireNonNull(result, "result must not be null");
        this.appliedRules.add(result);
    }

    public void recordCouponDiscount(AppliedRuleResult result) {
        Objects.requireNonNull(result, "result must not be null");
        this.appliedRules.add(result);
        this.couponResult = result;
        this.couponEffectiveDiscount = result.getAppliedDiscount();
        this.couponConsumable = MoneyUtils.isPositive(this.couponEffectiveDiscount);
    }

    public void syncCouponOutcomeAfterCap(BigDecimal appliedCapPercent, BigDecimal appliedCapAmount) {
        this.capPercent = MoneyUtils.scale(appliedCapPercent);
        this.capAmount = MoneyUtils.scale(appliedCapAmount);

        if (this.coupon == null || this.couponResult == null) {
            return;
        }

        BigDecimal effective = this.couponResult.getAppliedDiscount();
        BigDecimal requested = this.couponResult.getRequestedDiscount();
        this.couponEffectiveDiscount = effective;

        if (MoneyUtils.isZero(effective)) {
            this.couponConsumable = false;
            this.couponNote = "Coupon " + coupon.getCode()
                    + " was not consumed because its effective discount after the "
                    + this.capPercent.toPlainString() + "% max discount cap ("
                    + this.capAmount.toPlainString() + ") is 0.00.";
            this.couponResult.appendDescription("Trimmed to 0.00 by cap; coupon NOT consumed.");
        } else if (MoneyUtils.isGreaterThan(requested, effective)) {
            this.couponConsumable = true;
            this.couponNote = "Coupon " + coupon.getCode()
                    + " was partly trimmed from " + requested.toPlainString()
                    + " to " + effective.toPlainString()
                    + " due to the " + this.capPercent.toPlainString() + "% max discount cap ("
                    + this.capAmount.toPlainString() + "); coupon consumed.";
            this.couponResult.appendDescription(
                    "Partly trimmed from " + requested.toPlainString()
                            + " to " + effective.toPlainString() + " by cap."
            );
        } else {
            this.couponConsumable = true;
            this.couponNote = null;
        }
    }

    public void recordCapMetadata(BigDecimal appliedCapPercent, BigDecimal appliedCapAmount) {
        this.capPercent = MoneyUtils.scale(appliedCapPercent);
        this.capAmount = MoneyUtils.scale(appliedCapAmount);
    }

    public BigDecimal getTotalDiscount() {
        BigDecimal total = MoneyUtils.ZERO;
        for (AppliedRuleResult rule : appliedRules) {
            total = total.add(rule.getAppliedDiscount());
        }
        return MoneyUtils.scale(total);
    }

    public BigDecimal getFinalPayableAmount() {
        BigDecimal payable = baseSubtotal.subtract(getTotalDiscount());
        return MoneyUtils.max(MoneyUtils.ZERO, MoneyUtils.scale(payable));
    }

    public int getQuantity() {
        return quantity;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public BigDecimal getBaseSubtotal() {
        return baseSubtotal;
    }

    public CustomerTier getCustomerTier() {
        return customerTier;
    }

    public Coupon getCoupon() {
        return coupon;
    }

    public List<PricingRuleConfig> getRuleConfigs() {
        return ruleConfigs;
    }

    public Instant getEvaluatedAt() {
        return evaluatedAt;
    }

    public List<AppliedRuleResult> getAppliedRules() {
        return Collections.unmodifiableList(appliedRules);
    }

    public AppliedRuleResult getCouponResult() {
        return couponResult;
    }

    public boolean isCouponConsumable() {
        return couponConsumable;
    }

    public BigDecimal getCouponEffectiveDiscount() {
        return couponEffectiveDiscount;
    }

    public String getCouponNote() {
        return couponNote;
    }

    public BigDecimal getCapPercent() {
        return capPercent;
    }

    public BigDecimal getCapAmount() {
        return capAmount;
    }
}
