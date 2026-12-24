package com.pricematrix.service;

import com.pricematrix.dto.AppliedRuleResponse;
import com.pricematrix.dto.CalculatePricingRequest;
import com.pricematrix.dto.CouponStatus;
import com.pricematrix.dto.PricingCalculationResponse;
import com.pricematrix.exception.CouponExpiredException;
import com.pricematrix.exception.CouponInactiveException;
import com.pricematrix.exception.CouponNotFoundException;
import com.pricematrix.exception.CouponQuotaExhaustedException;
import com.pricematrix.model.Coupon;
import com.pricematrix.repository.CouponRepository;
import com.pricematrix.rule.AppliedRuleResult;
import com.pricematrix.rule.MoneyUtils;
import com.pricematrix.rule.PricingContext;
import java.time.Clock;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Orchestrates dry-run pricing calculations.
 * Per RULES.md, calculate() is strictly read-only and NEVER writes to the database.
 */
@Service
public class PricingService {

    private final PricingEngineService pricingEngineService;
    private final CouponRepository couponRepository;
    private final Clock clock;

    public PricingService(
            PricingEngineService pricingEngineService,
            CouponRepository couponRepository,
            Clock clock
    ) {
        this.pricingEngineService = pricingEngineService;
        this.couponRepository = couponRepository;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public PricingCalculationResponse calculate(CalculatePricingRequest request) {
        String normalizedCode = request.normalizedCouponCode();
        Coupon coupon = null;

        if (normalizedCode != null) {
            coupon = couponRepository.findByCode(normalizedCode)
                    .orElseThrow(() -> new CouponNotFoundException(normalizedCode));
            validateCouponAvailable(coupon);
        }

        PricingContext context = pricingEngineService.calculate(
                request.quantity(),
                request.unitPrice(),
                request.customerTier(),
                coupon
        );

        return toResponse(context);
    }

    private void validateCouponAvailable(Coupon coupon) {
        if (!coupon.isActive()) {
            throw new CouponInactiveException(coupon.getCode());
        }
        if (coupon.getExpiresAt() != null && !coupon.getExpiresAt().isAfter(clock.instant())) {
            throw new CouponExpiredException(coupon.getCode());
        }
        if (!coupon.hasRemainingQuota()) {
            throw new CouponQuotaExhaustedException(coupon.getCode());
        }
    }

    private PricingCalculationResponse toResponse(PricingContext context) {
        List<AppliedRuleResponse> applied = context.getAppliedRules().stream()
                .map(r -> new AppliedRuleResponse(
                        r.getRuleCode(),
                        r.getRuleType(),
                        r.getRequestedDiscount(),
                        r.getAppliedDiscount(),
                        r.getTrimmedAmount(),
                        r.getDescription()
                ))
                .toList();

        CouponStatus status = resolveCouponStatus(context);
        String message = resolveMessage(context, status);

        return new PricingCalculationResponse(
                context.getBaseSubtotal(),
                applied,
                context.getTotalDiscount(),
                context.getFinalPayableAmount(),
                status,
                message
        );
    }

    private CouponStatus resolveCouponStatus(PricingContext context) {
        if (context.getCoupon() == null) {
            return CouponStatus.NONE;
        }
        AppliedRuleResult couponResult = context.getCouponResult();
        if (couponResult == null || MoneyUtils.isZero(couponResult.getAppliedDiscount())) {
            return CouponStatus.NOT_CONSUMED_CAP;
        }
        if (MoneyUtils.isGreaterThan(couponResult.getTrimmedAmount(), MoneyUtils.ZERO)) {
            return CouponStatus.PARTLY_TRIMMED;
        }
        return CouponStatus.APPLIED;
    }

    private String resolveMessage(PricingContext context, CouponStatus status) {
        return switch (status) {
            case NONE -> "Pricing calculated successfully (dry run, no coupon provided).";
            case APPLIED -> "Coupon " + context.getCoupon().getCode()
                    + " applied for " + context.getCouponEffectiveDiscount().toPlainString()
                    + " (dry run, quota not consumed).";
            case PARTLY_TRIMMED, NOT_CONSUMED_CAP -> context.getCouponNote() != null
                    ? context.getCouponNote()
                    : "Coupon " + context.getCoupon().getCode() + " evaluated with status " + status + ".";
        };
    }
}
