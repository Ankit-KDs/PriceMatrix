package com.pricematrix.rule;

import com.pricematrix.model.PricingRuleConfig;
import com.pricematrix.model.PricingRuleType;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Applies the matching customer tier rebate calculated on baseSubtotal (additive with bulk).
 * Rates come strictly from pricing_rules table configuration.
 */
@Component
public class CustomerTierRule implements PricingRule {

    private static final Logger log = LoggerFactory.getLogger(CustomerTierRule.class);

    @Override
    public int order() {
        return CUSTOMER_TIER_ORDER;
    }

    @Override
    public void apply(PricingContext context) {
        Optional<PricingRuleConfig> matching = context.getRuleConfigs().stream()
                .filter(PricingRuleConfig::isActive)
                .filter(r -> r.getRuleType() == PricingRuleType.CUSTOMER_TIER)
                .filter(r -> r.getCustomerTier() == context.getCustomerTier())
                .min(Comparator.comparingInt(PricingRuleConfig::getPriorityOrder));

        if (matching.isEmpty()) {
            log.info("[TIER] No customer tier rule matched for tier={}", context.getCustomerTier());
            return;
        }

        PricingRuleConfig rule = matching.get();
        BigDecimal discount = MoneyUtils.percentageOf(context.getBaseSubtotal(), rule.getRatePercent());
        if (!MoneyUtils.isPositive(discount)) {
            log.info("[TIER] Rule {} matched but discount is 0.00", rule.getRuleCode());
            return;
        }

        String description = rule.getRatePercent().toPlainString()
                + "% " + context.getCustomerTier().name() + " tier rebate on baseSubtotal";
        context.addDiscount(new AppliedRuleResult(
                rule.getRuleCode(),
                PricingRuleType.CUSTOMER_TIER.name(),
                discount,
                description
        ));

        log.info("[TIER] Applied rule={} tier={} rate={}% baseSubtotal={} discount={}",
                rule.getRuleCode(), context.getCustomerTier(), rule.getRatePercent(),
                context.getBaseSubtotal(), discount);
    }
}
