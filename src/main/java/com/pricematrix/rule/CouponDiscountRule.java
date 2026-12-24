package com.pricematrix.rule;

import com.pricematrix.exception.CouponExpiredException;
import com.pricematrix.exception.CouponInactiveException;
import com.pricematrix.model.Coupon;
import com.pricematrix.model.CouponDiscountType;
import java.math.BigDecimal;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Evaluates at most one coupon against the order.
 * Pure calculation only: NEVER modifies coupon usage count.
 */
@Component
public class CouponDiscountRule implements PricingRule {

    public static final String RULE_TYPE = "COUPON";
    private static final Logger log = LoggerFactory.getLogger(CouponDiscountRule.class);

    @Override
    public int order() {
        return COUPON_ORDER;
    }

    @Override
    public void apply(PricingContext context) {
        Coupon coupon = context.getCoupon();
        if (coupon == null) {
            log.info("[COUPON] No coupon provided");
            return;
        }

        if (!coupon.isActive()) {
            log.warn("[COUPON] Rejected inactive coupon code={}", coupon.getCode());
            throw new CouponInactiveException(coupon.getCode());
        }

        if (coupon.getExpiresAt() != null && !coupon.getExpiresAt().isAfter(context.getEvaluatedAt())) {
            log.warn("[COUPON] Rejected expired coupon code={} expiresAt={} evaluatedAt={}",
                    coupon.getCode(), coupon.getExpiresAt(), context.getEvaluatedAt());
            throw new CouponExpiredException(coupon.getCode());
        }

        BigDecimal rawDiscount = calculateRawDiscount(coupon, context.getBaseSubtotal());
        BigDecimal remainingPayable = MoneyUtils.max(
                MoneyUtils.ZERO,
                MoneyUtils.scale(context.getBaseSubtotal().subtract(context.getTotalDiscount()))
        );
        BigDecimal appliedDiscount = MoneyUtils.min(rawDiscount, remainingPayable);

        String description;
        if (coupon.getDiscountType() == CouponDiscountType.FLAT) {
            description = "Flat coupon " + coupon.getCode() + " ("
                    + MoneyUtils.scale(coupon.getDiscountValue()).toPlainString() + ")";
        } else {
            description = coupon.getDiscountValue().toPlainString()
                    + "% coupon " + coupon.getCode() + " on baseSubtotal";
        }

        if (MoneyUtils.isGreaterThan(rawDiscount, appliedDiscount)) {
            description = description + " clamped to remaining payable " + appliedDiscount.toPlainString() + ".";
        }

        AppliedRuleResult result = new AppliedRuleResult(
                coupon.getCode(),
                RULE_TYPE,
                appliedDiscount,
                description
        );
        context.recordCouponDiscount(result);

        log.info("[COUPON] Evaluated code={} type={} rawDiscount={} appliedPreCap={} remainingPayable={}",
                coupon.getCode(), coupon.getDiscountType(), rawDiscount, appliedDiscount, remainingPayable);
    }

    private BigDecimal calculateRawDiscount(Coupon coupon, BigDecimal baseSubtotal) {
        if (coupon.getDiscountType() == CouponDiscountType.FLAT) {
            return MoneyUtils.scale(coupon.getDiscountValue());
        }
        return MoneyUtils.percentageOf(baseSubtotal, coupon.getDiscountValue());
    }
}
