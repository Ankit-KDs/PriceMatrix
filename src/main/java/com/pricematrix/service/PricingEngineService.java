package com.pricematrix.service;

import com.pricematrix.model.Coupon;
import com.pricematrix.model.CustomerTier;
import com.pricematrix.model.PricingRuleConfig;
import com.pricematrix.repository.PricingRuleRepository;
import com.pricematrix.rule.PricingContext;
import com.pricematrix.rule.PricingRule;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * Orchestrates the ordered chain of {@link PricingRule} beans.
 * Follows Open/Closed Principle: adding a new PricingRule bean requires zero edits here.
 * Pure calculation only: never mutates coupon usage or writes to the database.
 */
@Service
public class PricingEngineService {

    private static final Logger log = LoggerFactory.getLogger(PricingEngineService.class);

    private final List<PricingRule> orderedRules;
    private final PricingRuleRepository pricingRuleRepository;
    private final Clock clock;

    @Autowired
    public PricingEngineService(
            List<PricingRule> rules,
            PricingRuleRepository pricingRuleRepository,
            Clock clock
    ) {
        this.orderedRules = rules.stream()
                .sorted(Comparator.comparingInt(PricingRule::order))
                .toList();
        this.pricingRuleRepository = pricingRuleRepository;
        this.clock = clock;
    }

    public PricingContext calculate(
            int quantity,
            BigDecimal unitPrice,
            CustomerTier customerTier,
            Coupon coupon
    ) {
        List<PricingRuleConfig> activeRules = pricingRuleRepository.findByActiveTrueOrderByPriorityOrderAsc();
        Instant evaluatedAt = clock.instant();
        return calculate(quantity, unitPrice, customerTier, coupon, activeRules, evaluatedAt);
    }

    public PricingContext calculate(
            int quantity,
            BigDecimal unitPrice,
            CustomerTier customerTier,
            Coupon coupon,
            List<PricingRuleConfig> activeRules,
            Instant evaluatedAt
    ) {
        PricingContext context = new PricingContext(
                quantity,
                unitPrice,
                customerTier,
                coupon,
                activeRules,
                evaluatedAt
        );

        log.info("[ENGINE] Starting calculation qty={} unitPrice={} baseSubtotal={} tier={} coupon={}",
                quantity, unitPrice, context.getBaseSubtotal(), customerTier,
                coupon != null ? coupon.getCode() : "NONE");

        for (PricingRule rule : orderedRules) {
            rule.apply(context);
        }

        log.info("[ENGINE] Completed calculation baseSubtotal={} totalDiscount={} finalPayable={} couponConsumable={}",
                context.getBaseSubtotal(), context.getTotalDiscount(),
                context.getFinalPayableAmount(), context.isCouponConsumable());

        return context;
    }
}
