package com.pricematrix;

import com.pricematrix.exception.CouponExpiredException;
import com.pricematrix.exception.CouponInactiveException;
import com.pricematrix.model.Coupon;
import com.pricematrix.model.CouponDiscountType;
import com.pricematrix.model.CustomerTier;
import com.pricematrix.model.PricingRuleConfig;
import com.pricematrix.model.PricingRuleType;
import com.pricematrix.repository.PricingRuleRepository;
import com.pricematrix.rule.AppliedRuleResult;
import com.pricematrix.rule.BulkDiscountRule;
import com.pricematrix.rule.CouponDiscountRule;
import com.pricematrix.rule.CustomerTierRule;
import com.pricematrix.rule.MaxDiscountCapRule;
import com.pricematrix.rule.MoneyUtils;
import com.pricematrix.rule.PricingContext;
import com.pricematrix.rule.PricingRule;
import com.pricematrix.service.PricingEngineService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PricingEngineServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-24T12:00:00Z");

    @Mock
    private PricingRuleRepository pricingRuleRepository;

    private PricingEngineService engine;
    private List<PricingRuleConfig> defaultRules;

    @BeforeEach
    void setUp() {
        defaultRules = List.of(
                new PricingRuleConfig(
                        "BULK_100_PLUS", PricingRuleType.BULK_DISCOUNT, 1,
                        new BigDecimal("10.00"), 100, null, true, "100+ units 10%"
                ),
                new PricingRuleConfig(
                        "TIER_VIP", PricingRuleType.CUSTOMER_TIER, 2,
                        new BigDecimal("5.00"), null, CustomerTier.VIP, true, "VIP 5%"
                ),
                new PricingRuleConfig(
                        "MAX_CAP_15", PricingRuleType.MAX_DISCOUNT_CAP, 4,
                        new BigDecimal("15.00"), null, null, true, "15% cap"
                )
        );

        // Intentionally passed out of order to prove engine sorts by PricingRule.order()
        List<PricingRule> rules = List.of(
                new MaxDiscountCapRule(),
                new CouponDiscountRule(),
                new BulkDiscountRule(),
                new CustomerTierRule()
        );
        Clock fixedClock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        engine = new PricingEngineService(rules, pricingRuleRepository, fixedClock);
    }

    @Test
    void standard120UnitsTotal100000WithSave2000Applies12000DiscountAndPayable88000() {
        when(pricingRuleRepository.findByActiveTrueOrderByPriorityOrderAsc()).thenReturn(defaultRules);
        Coupon save2000 = spy(new Coupon(
                "SAVE2000", CouponDiscountType.FLAT, new BigDecimal("2000.00"), 5, null, true
        ));
        BigDecimal unitPrice = new BigDecimal("833.333333"); // 120 * 833.333333 -> 100000.00 (HALF_UP)

        PricingContext result = engine.calculate(120, unitPrice, CustomerTier.STANDARD, save2000);

        assertThat(result.getBaseSubtotal()).isEqualByComparingTo("100000.00");
        assertThat(result.getTotalDiscount()).isEqualByComparingTo("12000.00");
        assertThat(result.getFinalPayableAmount()).isEqualByComparingTo("88000.00");
        assertThat(result.isCouponConsumable()).isTrue();
        assertThat(result.getCouponEffectiveDiscount()).isEqualByComparingTo("2000.00");
        assertThat(result.getCouponNote()).isNull();
        assertThat(result.getAppliedRules()).hasSize(2);

        // Engine only calculates; never mutates coupon usage
        assertThat(save2000.getCurrentUses()).isZero();
        verify(save2000, never()).incrementUses();
        verify(pricingRuleRepository).findByActiveTrueOrderByPriorityOrderAsc();
        verifyNoMoreInteractions(pricingRuleRepository);
    }

    @Test
    void vip120UnitsTotal100000WithSave2000CapsAt15000AndDoesNotConsumeCoupon() {
        when(pricingRuleRepository.findByActiveTrueOrderByPriorityOrderAsc()).thenReturn(defaultRules);
        Coupon save2000 = spy(new Coupon(
                "SAVE2000", CouponDiscountType.FLAT, new BigDecimal("2000.00"), 5, null, true
        ));
        BigDecimal unitPrice = new BigDecimal("833.333333");

        PricingContext result = engine.calculate(120, unitPrice, CustomerTier.VIP, save2000);

        assertThat(result.getBaseSubtotal()).isEqualByComparingTo("100000.00");
        assertThat(result.getTotalDiscount()).isEqualByComparingTo("15000.00");
        assertThat(result.getFinalPayableAmount()).isEqualByComparingTo("85000.00");
        assertThat(result.isCouponConsumable()).isFalse();
        assertThat(result.getCouponEffectiveDiscount()).isEqualByComparingTo("0.00");
        assertThat(result.getCouponNote())
                .isNotBlank()
                .contains("SAVE2000")
                .contains("15.00%")
                .contains("0.00");

        // Verify bulk and tier were both applied additively on baseSubtotal
        assertThat(result.getAppliedRules().get(0).getAppliedDiscount()).isEqualByComparingTo("10000.00");
        assertThat(result.getAppliedRules().get(1).getAppliedDiscount()).isEqualByComparingTo("5000.00");
        assertThat(result.getAppliedRules().get(2).getRequestedDiscount()).isEqualByComparingTo("2000.00");
        assertThat(result.getAppliedRules().get(2).getAppliedDiscount()).isEqualByComparingTo("0.00");
        assertThat(result.getAppliedRules().get(2).getTrimmedAmount()).isEqualByComparingTo("2000.00");

        assertThat(save2000.getCurrentUses()).isZero();
        verify(save2000, never()).incrementUses();
    }

    @Test
    void bulkThresholdBoundary99Vs100Units() {
        when(pricingRuleRepository.findByActiveTrueOrderByPriorityOrderAsc()).thenReturn(defaultRules);

        PricingContext qty99 = engine.calculate(99, new BigDecimal("100.00"), CustomerTier.STANDARD, null);
        assertThat(qty99.getBaseSubtotal()).isEqualByComparingTo("9900.00");
        assertThat(qty99.getTotalDiscount()).isEqualByComparingTo("0.00");
        assertThat(qty99.getFinalPayableAmount()).isEqualByComparingTo("9900.00");

        PricingContext qty100 = engine.calculate(100, new BigDecimal("100.00"), CustomerTier.STANDARD, null);
        assertThat(qty100.getBaseSubtotal()).isEqualByComparingTo("10000.00");
        assertThat(qty100.getTotalDiscount()).isEqualByComparingTo("1000.00");
        assertThat(qty100.getFinalPayableAmount()).isEqualByComparingTo("9000.00");
    }

    @Test
    void roundingUsesScale2HalfUp() {
        when(pricingRuleRepository.findByActiveTrueOrderByPriorityOrderAsc()).thenReturn(defaultRules);

        // baseSubtotal = 0.10, VIP 5% = 0.005 -> HALF_UP = 0.01, payable = 0.09
        PricingContext halfUpTiny = engine.calculate(1, new BigDecimal("0.10"), CustomerTier.VIP, null);
        assertThat(halfUpTiny.getBaseSubtotal()).isEqualByComparingTo("0.10");
        assertThat(halfUpTiny.getTotalDiscount()).isEqualByComparingTo("0.01");
        assertThat(halfUpTiny.getTotalDiscount().scale()).isEqualTo(2);
        assertThat(halfUpTiny.getFinalPayableAmount()).isEqualByComparingTo("0.09");

        // baseSubtotal = 3 * 33.335 = 100.005 -> HALF_UP = 100.01, VIP 5% = 5.0005 -> 5.00, payable = 95.01
        PricingContext halfUpSubtotal = engine.calculate(3, new BigDecimal("33.335"), CustomerTier.VIP, null);
        assertThat(halfUpSubtotal.getBaseSubtotal()).isEqualByComparingTo("100.01");
        assertThat(halfUpSubtotal.getTotalDiscount()).isEqualByComparingTo("5.00");
        assertThat(halfUpSubtotal.getFinalPayableAmount()).isEqualByComparingTo("95.01");
    }

    @Test
    void expiredCouponThrowsCouponExpiredException() {
        when(pricingRuleRepository.findByActiveTrueOrderByPriorityOrderAsc()).thenReturn(defaultRules);
        Coupon pastCoupon = new Coupon(
                "OLD100", CouponDiscountType.FLAT, new BigDecimal("100.00"), 5,
                FIXED_NOW.minusSeconds(1), true
        );
        Coupon boundaryCoupon = new Coupon(
                "EDGE100", CouponDiscountType.FLAT, new BigDecimal("100.00"), 5,
                FIXED_NOW, true
        );

        assertThatThrownBy(() -> engine.calculate(10, new BigDecimal("100.00"), CustomerTier.STANDARD, pastCoupon))
                .isInstanceOf(CouponExpiredException.class)
                .hasMessageContaining("OLD100");

        assertThatThrownBy(() -> engine.calculate(10, new BigDecimal("100.00"), CustomerTier.STANDARD, boundaryCoupon))
                .isInstanceOf(CouponExpiredException.class)
                .hasMessageContaining("EDGE100");
    }

    @Test
    void inactiveCouponThrowsCouponInactiveException() {
        when(pricingRuleRepository.findByActiveTrueOrderByPriorityOrderAsc()).thenReturn(defaultRules);
        Coupon inactive = new Coupon(
                "OFF500", CouponDiscountType.FLAT, new BigDecimal("500.00"), 5,
                FIXED_NOW.plusSeconds(3600), false
        );

        assertThatThrownBy(() -> engine.calculate(10, new BigDecimal("100.00"), CustomerTier.STANDARD, inactive))
                .isInstanceOf(CouponInactiveException.class)
                .hasMessageContaining("OFF500");
    }

    @Test
    void flatCouponLargerThanOrderNeverProducesNegativePayable() {
        // Case 1: With 15% cap active -> coupon clamped to 1000.00, then capped to 150.00
        when(pricingRuleRepository.findByActiveTrueOrderByPriorityOrderAsc()).thenReturn(defaultRules);
        Coupon save2000 = new Coupon(
                "SAVE2000", CouponDiscountType.FLAT, new BigDecimal("2000.00"), 5, null, true
        );

        PricingContext withCap = engine.calculate(10, new BigDecimal("100.00"), CustomerTier.STANDARD, save2000);
        assertThat(withCap.getBaseSubtotal()).isEqualByComparingTo("1000.00");
        assertThat(withCap.getTotalDiscount()).isEqualByComparingTo("150.00");
        assertThat(withCap.getFinalPayableAmount()).isEqualByComparingTo("850.00");
        assertThat(withCap.isCouponConsumable()).isTrue();
        assertThat(withCap.getCouponEffectiveDiscount()).isEqualByComparingTo("150.00");
        assertThat(withCap.getCouponNote()).contains("partly trimmed");

        // Case 2: Without cap rule -> coupon clamped to order subtotal (1000.00), payable = 0.00
        List<PricingRuleConfig> noCapRules = defaultRules.stream()
                .filter(r -> r.getRuleType() != PricingRuleType.MAX_DISCOUNT_CAP)
                .toList();
        when(pricingRuleRepository.findByActiveTrueOrderByPriorityOrderAsc()).thenReturn(noCapRules);

        PricingContext withoutCap = engine.calculate(10, new BigDecimal("100.00"), CustomerTier.STANDARD, save2000);
        assertThat(withoutCap.getBaseSubtotal()).isEqualByComparingTo("1000.00");
        assertThat(withoutCap.getTotalDiscount()).isEqualByComparingTo("1000.00");
        assertThat(withoutCap.getFinalPayableAmount()).isEqualByComparingTo("0.00");
        assertThat(withoutCap.isCouponConsumable()).isTrue();
        assertThat(withoutCap.getCouponEffectiveDiscount()).isEqualByComparingTo("1000.00");
    }

    @Test
    void partlyTrimmedCouponRemainsConsumableWithEffectiveAmount() {
        when(pricingRuleRepository.findByActiveTrueOrderByPriorityOrderAsc()).thenReturn(defaultRules);
        Coupon flat800 = new Coupon(
                "SAVE800", CouponDiscountType.FLAT, new BigDecimal("800.00"), 5, null, true
        );

        // base = 10000.00, bulk 10% = 1000.00, coupon = 800.00, cap 15% = 1500.00 -> coupon trimmed to 500.00
        PricingContext result = engine.calculate(100, new BigDecimal("100.00"), CustomerTier.STANDARD, flat800);

        assertThat(result.getTotalDiscount()).isEqualByComparingTo("1500.00");
        assertThat(result.getFinalPayableAmount()).isEqualByComparingTo("8500.00");
        assertThat(result.isCouponConsumable()).isTrue();
        assertThat(result.getCouponEffectiveDiscount()).isEqualByComparingTo("500.00");
        assertThat(result.getCouponNote()).contains("500.00").contains("800.00");
    }

    @Test
    void addingCustomRuleRequiresNoEngineModification() {
        when(pricingRuleRepository.findByActiveTrueOrderByPriorityOrderAsc()).thenReturn(defaultRules);

        PricingRule seasonalRebate = new PricingRule() {
            @Override
            public int order() {
                return 25; // slots between CustomerTier (20) and Coupon (30)
            }

            @Override
            public void apply(PricingContext context) {
                BigDecimal rebate = MoneyUtils.percentageOf(context.getBaseSubtotal(), new BigDecimal("2.00"));
                context.addDiscount(new AppliedRuleResult("SEASONAL_2", "SEASONAL", rebate, "2% seasonal rebate"));
            }
        };

        PricingEngineService extendedEngine = new PricingEngineService(
                List.of(new MaxDiscountCapRule(), seasonalRebate, new BulkDiscountRule(), new CustomerTierRule(), new CouponDiscountRule()),
                pricingRuleRepository,
                Clock.fixed(FIXED_NOW, ZoneOffset.UTC)
        );

        // base = 10000.00, bulk 10% = 1000.00, seasonal 2% = 200.00, total = 1200.00 <= cap 1500.00
        PricingContext result = extendedEngine.calculate(100, new BigDecimal("100.00"), CustomerTier.STANDARD, null);
        assertThat(result.getAppliedRules()).extracting(AppliedRuleResult::getRuleCode)
                .containsExactly("BULK_100_PLUS", "SEASONAL_2");
        assertThat(result.getTotalDiscount()).isEqualByComparingTo("1200.00");
        assertThat(result.getFinalPayableAmount()).isEqualByComparingTo("8800.00");
    }

    @Test
    void multipleBulkRulesPickHighestQualifyingThresholdOnly() {
        List<PricingRuleConfig> tieredBulkRules = List.of(
                new PricingRuleConfig("BULK_50_PLUS", PricingRuleType.BULK_DISCOUNT, 1,
                        new BigDecimal("5.00"), 50, null, true, "50+ units 5%"),
                new PricingRuleConfig("BULK_100_PLUS", PricingRuleType.BULK_DISCOUNT, 2,
                        new BigDecimal("10.00"), 100, null, true, "100+ units 10%"),
                new PricingRuleConfig("MAX_CAP_15", PricingRuleType.MAX_DISCOUNT_CAP, 4,
                        new BigDecimal("15.00"), null, null, true, "15% cap")
        );
        when(pricingRuleRepository.findByActiveTrueOrderByPriorityOrderAsc()).thenReturn(tieredBulkRules);

        PricingContext result = engine.calculate(120, new BigDecimal("100.00"), CustomerTier.STANDARD, null);
        assertThat(result.getAppliedRules()).hasSize(1);
        assertThat(result.getAppliedRules().get(0).getRuleCode()).isEqualTo("BULK_100_PLUS");
        assertThat(result.getTotalDiscount()).isEqualByComparingTo("1200.00");
    }

    @Test
    void capTrimsTierDiscountAfterCouponWhenStillOverCap() {
        List<PricingRuleConfig> highTierRules = List.of(
                new PricingRuleConfig("BULK_100_PLUS", PricingRuleType.BULK_DISCOUNT, 1,
                        new BigDecimal("10.00"), 100, null, true, "100+ units 10%"),
                new PricingRuleConfig("TIER_VIP", PricingRuleType.CUSTOMER_TIER, 2,
                        new BigDecimal("8.00"), null, CustomerTier.VIP, true, "VIP 8%"),
                new PricingRuleConfig("MAX_CAP_15", PricingRuleType.MAX_DISCOUNT_CAP, 4,
                        new BigDecimal("15.00"), null, null, true, "15% cap")
        );
        when(pricingRuleRepository.findByActiveTrueOrderByPriorityOrderAsc()).thenReturn(highTierRules);

        // base = 10000.00, bulk = 1000.00, tier = 800.00 (trimmed to 500.00), total = 1500.00
        PricingContext result = engine.calculate(100, new BigDecimal("100.00"), CustomerTier.VIP, null);
        assertThat(result.getTotalDiscount()).isEqualByComparingTo("1500.00");
        assertThat(result.getFinalPayableAmount()).isEqualByComparingTo("8500.00");
        assertThat(result.getAppliedRules().get(0).getAppliedDiscount()).isEqualByComparingTo("1000.00");
        assertThat(result.getAppliedRules().get(1).getAppliedDiscount()).isEqualByComparingTo("500.00");
        assertThat(result.getAppliedRules().get(1).getTrimmedAmount()).isEqualByComparingTo("300.00");
    }
}
