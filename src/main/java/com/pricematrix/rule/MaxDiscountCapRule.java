package com.pricematrix.rule;

import com.pricematrix.model.PricingRuleConfig;
import com.pricematrix.model.PricingRuleType;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Enforces the configurable maximum discount cap from pricing_rules.
 * When total discounts exceed the cap, trims the LAST applied discount first.
 */
@Component
public class MaxDiscountCapRule implements PricingRule {

    private static final Logger log = LoggerFactory.getLogger(MaxDiscountCapRule.class);

    @Override
    public int order() {
        return MAX_CAP_ORDER;
    }

    @Override
    public void apply(PricingContext context) {
        Optional<PricingRuleConfig> capRuleOpt = context.getRuleConfigs().stream()
                .filter(PricingRuleConfig::isActive)
                .filter(r -> r.getRuleType() == PricingRuleType.MAX_DISCOUNT_CAP)
                .min(Comparator.comparingInt(PricingRuleConfig::getPriorityOrder));

        if (capRuleOpt.isEmpty()) {
            log.warn("[CAP] No active MAX_DISCOUNT_CAP rule configured; skipping cap enforcement");
            return;
        }

        PricingRuleConfig capRule = capRuleOpt.get();
        BigDecimal capPercent = MoneyUtils.scale(capRule.getRatePercent());
        BigDecimal capAmount = MoneyUtils.percentageOf(context.getBaseSubtotal(), capPercent);
        BigDecimal totalBeforeCap = context.getTotalDiscount();

        if (!MoneyUtils.isGreaterThan(totalBeforeCap, capAmount)) {
            context.recordCapMetadata(capPercent, capAmount);
            log.info("[CAP] Rule={} cap={}% ({}) satisfied: totalDiscount={}",
                    capRule.getRuleCode(), capPercent, capAmount, totalBeforeCap);
            return;
        }

        BigDecimal excess = MoneyUtils.scale(totalBeforeCap.subtract(capAmount));
        List<AppliedRuleResult> applied = context.getAppliedRules();

        for (int i = applied.size() - 1; i >= 0 && MoneyUtils.isPositive(excess); i--) {
            AppliedRuleResult step = applied.get(i);
            BigDecimal before = step.getAppliedDiscount();
            step.trimBy(excess);
            BigDecimal trimmed = MoneyUtils.scale(before.subtract(step.getAppliedDiscount()));
            if (MoneyUtils.isPositive(trimmed)) {
                excess = MoneyUtils.scale(excess.subtract(trimmed));
                log.info("[CAP] Trimmed rule={} by {} (was {}, now {})",
                        step.getRuleCode(), trimmed, before, step.getAppliedDiscount());
            }
        }

        context.syncCouponOutcomeAfterCap(capPercent, capAmount);

        log.info("[CAP] Rule={} enforced cap={}% ({}): totalBefore={} totalAfter={} couponConsumable={}",
                capRule.getRuleCode(), capPercent, capAmount, totalBeforeCap,
                context.getTotalDiscount(), context.isCouponConsumable());
    }
}
