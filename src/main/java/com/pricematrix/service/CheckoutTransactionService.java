package com.pricematrix.service;

import com.pricematrix.dto.AppliedRuleResponse;
import com.pricematrix.dto.CheckoutRequest;
import com.pricematrix.dto.CheckoutResponse;
import com.pricematrix.dto.CouponStatus;
import com.pricematrix.exception.CouponExpiredException;
import com.pricematrix.exception.CouponInactiveException;
import com.pricematrix.exception.CouponNotFoundException;
import com.pricematrix.exception.CouponQuotaExhaustedException;
import com.pricematrix.exception.OrderReferenceConflictException;
import com.pricematrix.model.Coupon;
import com.pricematrix.model.CouponRedemption;
import com.pricematrix.model.PriceQuote;
import com.pricematrix.model.QuoteStatus;
import com.pricematrix.repository.CouponRedemptionRepository;
import com.pricematrix.repository.CouponRepository;
import com.pricematrix.repository.PriceQuoteRepository;
import com.pricematrix.rule.AppliedRuleResult;
import com.pricematrix.rule.MoneyUtils;
import com.pricematrix.rule.PricingContext;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.json.JsonMapper;

/**
 * Single-transaction boundary for checkout execution.
 *
 * <p>Critical concurrency rule (RULES.md): when a coupon code is present,
 * {@link CouponRepository#findByCodeForUpdate(String)} MUST be the FIRST time
 * that coupon row is loaded inside this transaction.
 */
@Service
public class CheckoutTransactionService {

    private static final Logger log = LoggerFactory.getLogger(CheckoutTransactionService.class);

    private final PricingEngineService pricingEngineService;
    private final CouponRepository couponRepository;
    private final PriceQuoteRepository priceQuoteRepository;
    private final CouponRedemptionRepository couponRedemptionRepository;
    private final JsonMapper jsonMapper;
    private final Clock clock;

    public CheckoutTransactionService(
            PricingEngineService pricingEngineService,
            CouponRepository couponRepository,
            PriceQuoteRepository priceQuoteRepository,
            CouponRedemptionRepository couponRedemptionRepository,
            JsonMapper jsonMapper,
            Clock clock
    ) {
        this.pricingEngineService = pricingEngineService;
        this.couponRepository = couponRepository;
        this.priceQuoteRepository = priceQuoteRepository;
        this.couponRedemptionRepository = couponRedemptionRepository;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
    }

    @Transactional
    public CheckoutResponse executeCheckout(CheckoutRequest request, String payloadHash) {
        String orderReference = request.normalizedOrderReference();
        String customerId = request.normalizedCustomerId();
        String couponCode = request.normalizedCouponCode();

        // 1. Idempotency check (does NOT touch coupons table or persistence context).
        Optional<PriceQuote> existingOpt = priceQuoteRepository.findByOrderReference(orderReference);
        if (existingOpt.isPresent()) {
            return replayOrConflict(existingOpt.get(), orderReference, payloadHash);
        }

        // 2. If coupon is supplied, PESSIMISTIC_WRITE lock MUST be its first load in this tx.
        Coupon coupon = null;
        if (couponCode != null) {
            coupon = couponRepository.findByCodeForUpdate(couponCode)
                    .orElseThrow(() -> new CouponNotFoundException(couponCode));

            Instant now = clock.instant();
            if (!coupon.isActive()) {
                throw new CouponInactiveException(coupon.getCode());
            }
            if (coupon.getExpiresAt() != null && !coupon.getExpiresAt().isAfter(now)) {
                throw new CouponExpiredException(coupon.getCode());
            }
            if (!coupon.hasRemainingQuota()) {
                throw new CouponQuotaExhaustedException(coupon.getCode());
            }
        }

        // 3. Price the order (pure engine calculation; never mutates coupon usage).
        PricingContext context = pricingEngineService.calculate(
                request.quantity(),
                request.unitPrice(),
                request.customerTier(),
                coupon
        );

        List<AppliedRuleResponse> appliedRules = context.getAppliedRules().stream()
                .map(r -> new AppliedRuleResponse(
                        r.getRuleCode(),
                        r.getRuleType(),
                        r.getRequestedDiscount(),
                        r.getAppliedDiscount(),
                        r.getTrimmedAmount(),
                        r.getDescription()
                ))
                .toList();

        CouponStatus couponStatus = resolveCouponStatus(context);
        boolean couponConsumed = coupon != null && context.isCouponConsumable();
        String message = resolveMessage(context, couponStatus, couponConsumed);
        String breakdownJson = jsonMapper.writeValueAsString(appliedRules);

        // 4. Persist quote first (saveAndFlush enforces unique order_reference immediately).
        PriceQuote quote = new PriceQuote(
                orderReference,
                customerId,
                request.customerTier(),
                request.quantity(),
                request.unitPrice(),
                context.getBaseSubtotal(),
                context.getTotalDiscount(),
                context.getFinalPayableAmount(),
                coupon,
                coupon != null ? coupon.getCode() : null,
                couponConsumed,
                context.getCouponNote(),
                payloadHash,
                breakdownJson,
                "{}",
                QuoteStatus.CHECKED_OUT
        );
        PriceQuote savedQuote = priceQuoteRepository.saveAndFlush(quote);

        CheckoutResponse response = new CheckoutResponse(
                savedQuote.getId(),
                savedQuote.getOrderReference(),
                savedQuote.getCustomerId(),
                savedQuote.getCustomerTier(),
                savedQuote.getQuantity(),
                savedQuote.getUnitPrice(),
                savedQuote.getBaseSubtotal(),
                appliedRules,
                savedQuote.getTotalDiscount(),
                savedQuote.getFinalPayableAmount(),
                savedQuote.getCouponCode(),
                couponConsumed,
                couponStatus,
                message,
                false,
                savedQuote.getCreatedAt()
        );
        savedQuote.setResponseJson(jsonMapper.writeValueAsString(response));

        // 5. Consume coupon and insert redemption row ONLY if effective discount > 0.00.
        if (couponConsumed) {
            coupon.incrementUses();
            couponRepository.saveAndFlush(coupon);

            CouponRedemption redemption = new CouponRedemption(
                    coupon,
                    savedQuote,
                    orderReference,
                    customerId,
                    context.getCouponEffectiveDiscount()
            );
            couponRedemptionRepository.saveAndFlush(redemption);
            log.info("[CHECKOUT] Consumed coupon={} orderRef={} deducted={} uses={}/{}",
                    coupon.getCode(), orderReference, context.getCouponEffectiveDiscount(),
                    coupon.getCurrentUses(), coupon.getMaxUses());
        } else if (coupon != null) {
            log.info("[CHECKOUT] Coupon={} NOT consumed for orderRef={} (effective discount 0.00 after cap)",
                    coupon.getCode(), orderReference);
        } else {
            log.info("[CHECKOUT] Saved quote without coupon orderRef={} finalPayable={}",
                    orderReference, savedQuote.getFinalPayableAmount());
        }

        return response;
    }

    /**
     * Called in a fresh read-only transaction after a concurrent unique-constraint rollback.
     */
    @Transactional(readOnly = true)
    public CheckoutResponse resolveExistingCheckout(String orderReference, String payloadHash) {
        PriceQuote existing = priceQuoteRepository.findByOrderReference(orderReference)
                .orElseThrow(() -> new OrderReferenceConflictException(
                        orderReference,
                        "Concurrent checkout conflict for orderReference: " + orderReference
                ));
        return replayOrConflict(existing, orderReference, payloadHash);
    }

    private CheckoutResponse replayOrConflict(PriceQuote existing, String orderReference, String payloadHash) {
        if (!existing.getRequestPayloadHash().equals(payloadHash)) {
            throw new OrderReferenceConflictException(
                    orderReference,
                    "orderReference '" + orderReference + "' was already used with a different payload."
            );
        }
        CheckoutResponse original = jsonMapper.readValue(existing.getResponseJson(), CheckoutResponse.class);
        log.info("[CHECKOUT] Idempotent replay for orderRef={} quoteId={}", orderReference, original.quoteId());
        return original.asReplayed();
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

    private String resolveMessage(PricingContext context, CouponStatus status, boolean couponConsumed) {
        return switch (status) {
            case NONE -> "Checkout completed successfully (no coupon applied).";
            case APPLIED -> "Checkout completed. Coupon " + context.getCoupon().getCode()
                    + " consumed for " + context.getCouponEffectiveDiscount().toPlainString() + ".";
            case PARTLY_TRIMMED, NOT_CONSUMED_CAP -> context.getCouponNote() != null
                    ? context.getCouponNote()
                    : "Checkout completed. Coupon " + context.getCoupon().getCode()
                            + (couponConsumed ? " consumed." : " not consumed.");
        };
    }
}
