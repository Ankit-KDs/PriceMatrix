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
 * Applies the highest qualifying bulk quantity discount calculated on baseSubtotal.
 * Thresholds and percentages come strictly from pricing_rules table configuration.
 */
@Component
public class BulkDiscountRule implements PricingRule {

    private static final Logger log = LoggerFactory.getLogger(BulkDiscountRule.class);

    @Override
    public int order() {
        return BULK_ORDER;
    }

    @Override
    public void apply(PricingContext context) {
        Optional<PricingRuleConfig> matching = context.getRuleConfigs().stream()
                .filter(PricingRuleConfig::isActive)
                .filter(r -> r.getRuleType() == PricingRuleType.BULK_DISCOUNT)
                .filter(r -> r.getMinQuantity() != null && context.getQuantity() >= r.getMinQuantity())
                .max(Comparator.comparingInt(PricingRuleConfig::getMinQuantity)
                        .thenComparing(PricingRuleConfig::getRatePercent));

        if (matching.isEmpty()) {
            log.info("[BULK] No bulk rule matched for quantity={}", context.getQuantity());
            return;
        }

        PricingRuleConfig rule = matching.get();
        BigDecimal discount = MoneyUtils.percentageOf(context.getBaseSubtotal(), rule.getRatePercent());
        if (!MoneyUtils.isPositive(discount)) {
            log.info("[BULK] Rule {} matched but discount is 0.00", rule.getRuleCode());
            return;
        }

        String description = rule.getRatePercent().toPlainString()
                + "% bulk discount on baseSubtotal (qty " + context.getQuantity()
                + " >= " + rule.getMinQuantity() + ")";
        context.addDiscount(new AppliedRuleResult(
                rule.getRuleCode(),
                PricingRuleType.BULK_DISCOUNT.name(),
                discount,
                description
        ));

        log.info("[BULK] Applied rule={} rate={}% baseSubtotal={} discount={}",
                rule.getRuleCode(), rule.getRatePercent(), context.getBaseSubtotal(), discount);
    }
}
