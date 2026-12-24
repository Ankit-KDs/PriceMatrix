package com.pricematrix;

import com.pricematrix.dto.CalculatePricingRequest;
import com.pricematrix.dto.CouponStatus;
import com.pricematrix.dto.PricingCalculationResponse;
import com.pricematrix.exception.CouponExpiredException;
import com.pricematrix.exception.CouponInactiveException;
import com.pricematrix.exception.CouponNotFoundException;
import com.pricematrix.exception.CouponQuotaExhaustedException;
import com.pricematrix.model.Coupon;
import com.pricematrix.model.CouponDiscountType;
import com.pricematrix.model.CustomerTier;
import com.pricematrix.model.PricingRuleConfig;
import com.pricematrix.model.PricingRuleType;
import com.pricematrix.repository.CouponRepository;
import com.pricematrix.repository.PricingRuleRepository;
import com.pricematrix.rule.BulkDiscountRule;
import com.pricematrix.rule.CouponDiscountRule;
import com.pricematrix.rule.CustomerTierRule;
import com.pricematrix.rule.MaxDiscountCapRule;
import com.pricematrix.service.PricingEngineService;
import com.pricematrix.service.PricingService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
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
class PricingServiceTest {

    private static final Instant FIXED_NOW = Instant.parse("2026-12-24T12:00:00Z");

    @Mock
    private PricingRuleRepository pricingRuleRepository;

    @Mock
    private CouponRepository couponRepository;

    private PricingService pricingService;
    private List<PricingRuleConfig> defaultRules;

    @BeforeEach
    void setUp() {
        Clock fixedClock = Clock.fixed(FIXED_NOW, ZoneOffset.UTC);
        PricingEngineService engine = new PricingEngineService(
                List.of(new BulkDiscountRule(), new CustomerTierRule(), new CouponDiscountRule(), new MaxDiscountCapRule()),
                pricingRuleRepository,
                fixedClock
        );
        pricingService = new PricingService(engine, couponRepository, fixedClock);
        defaultRules = List.of(
                new PricingRuleConfig("BULK_100_PLUS", PricingRuleType.BULK_DISCOUNT, 1,
                        new BigDecimal("10.00"), 100, null, true, "100+ 10%"),
                new PricingRuleConfig("TIER_VIP", PricingRuleType.CUSTOMER_TIER, 2,
                        new BigDecimal("5.00"), null, CustomerTier.VIP, true, "VIP 5%"),
                new PricingRuleConfig("MAX_CAP_15", PricingRuleType.MAX_DISCOUNT_CAP, 4,
                        new BigDecimal("15.00"), null, null, true, "15% cap")
        );
    }

    @Test
    void calculateWithoutCouponIsReadOnlyAndReturnsNoneStatus() {
        when(pricingRuleRepository.findByActiveTrueOrderByPriorityOrderAsc()).thenReturn(defaultRules);

        PricingCalculationResponse response = pricingService.calculate(
                new CalculatePricingRequest(100, new BigDecimal("100.00"), CustomerTier.STANDARD, "  ")
        );

        assertThat(response.baseSubtotal()).isEqualByComparingTo("10000.00");
        assertThat(response.totalDiscount()).isEqualByComparingTo("1000.00");
        assertThat(response.finalPayableAmount()).isEqualByComparingTo("9000.00");
        assertThat(response.couponStatus()).isEqualTo(CouponStatus.NONE);
        verifyNoMoreInteractions(couponRepository);
    }

    @Test
    void calculateWithCapTrimmedCouponReturnsNotConsumedCapAndNeverMutatesCoupon() {
        when(pricingRuleRepository.findByActiveTrueOrderByPriorityOrderAsc()).thenReturn(defaultRules);
        Coupon save2000 = spy(new Coupon("SAVE2000", CouponDiscountType.FLAT,
                new BigDecimal("2000.00"), 5, null, true));
        when(couponRepository.findByCode("SAVE2000")).thenReturn(Optional.of(save2000));

        PricingCalculationResponse response = pricingService.calculate(
                new CalculatePricingRequest(120, new BigDecimal("833.333333"), CustomerTier.VIP, "save2000")
        );

        assertThat(response.baseSubtotal()).isEqualByComparingTo("100000.00");
        assertThat(response.totalDiscount()).isEqualByComparingTo("15000.00");
        assertThat(response.finalPayableAmount()).isEqualByComparingTo("85000.00");
        assertThat(response.couponStatus()).isEqualTo(CouponStatus.NOT_CONSUMED_CAP);
        assertThat(response.message()).contains("SAVE2000").contains("0.00");

        verify(save2000, never()).incrementUses();
        verify(couponRepository).findByCode("SAVE2000");
        verifyNoMoreInteractions(couponRepository);
    }

    @Test
    void calculateWithPartlyTrimmedCouponReturnsPartlyTrimmedStatus() {
        when(pricingRuleRepository.findByActiveTrueOrderByPriorityOrderAsc()).thenReturn(defaultRules);
        Coupon save800 = new Coupon("SAVE800", CouponDiscountType.FLAT,
                new BigDecimal("800.00"), 5, null, true);
        when(couponRepository.findByCode("SAVE800")).thenReturn(Optional.of(save800));

        PricingCalculationResponse response = pricingService.calculate(
                new CalculatePricingRequest(100, new BigDecimal("100.00"), CustomerTier.STANDARD, "SAVE800")
        );

        assertThat(response.totalDiscount()).isEqualByComparingTo("1500.00");
        assertThat(response.finalPayableAmount()).isEqualByComparingTo("8500.00");
        assertThat(response.couponStatus()).isEqualTo(CouponStatus.PARTLY_TRIMMED);
        assertThat(response.message()).contains("500.00");
    }

    @Test
    void calculateThrowsDomainExceptionsForMissingInactiveExpiredAndExhaustedCoupon() {
        when(couponRepository.findByCode("MISSING")).thenReturn(Optional.empty());
        assertThatThrownBy(() -> pricingService.calculate(
                new CalculatePricingRequest(10, new BigDecimal("100.00"), CustomerTier.STANDARD, "MISSING")
        )).isInstanceOf(CouponNotFoundException.class);

        Coupon inactive = new Coupon("INACTIVE", CouponDiscountType.FLAT,
                new BigDecimal("100.00"), 5, null, false);
        when(couponRepository.findByCode("INACTIVE")).thenReturn(Optional.of(inactive));
        assertThatThrownBy(() -> pricingService.calculate(
                new CalculatePricingRequest(10, new BigDecimal("100.00"), CustomerTier.STANDARD, "INACTIVE")
        )).isInstanceOf(CouponInactiveException.class);

        Coupon expired = new Coupon("EXPIRED", CouponDiscountType.FLAT,
                new BigDecimal("100.00"), 5, FIXED_NOW.minusSeconds(60), true);
        when(couponRepository.findByCode("EXPIRED")).thenReturn(Optional.of(expired));
        assertThatThrownBy(() -> pricingService.calculate(
                new CalculatePricingRequest(10, new BigDecimal("100.00"), CustomerTier.STANDARD, "EXPIRED")
        )).isInstanceOf(CouponExpiredException.class);

        Coupon exhausted = new Coupon("USEDUP", CouponDiscountType.FLAT,
                new BigDecimal("100.00"), 1, null, true);
        exhausted.incrementUses();
        when(couponRepository.findByCode("USEDUP")).thenReturn(Optional.of(exhausted));
        assertThatThrownBy(() -> pricingService.calculate(
                new CalculatePricingRequest(10, new BigDecimal("100.00"), CustomerTier.STANDARD, "USEDUP")
        )).isInstanceOf(CouponQuotaExhaustedException.class);
    }
}
