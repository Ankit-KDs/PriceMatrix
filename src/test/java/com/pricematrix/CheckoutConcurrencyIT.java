package com.pricematrix;

import com.pricematrix.dto.CheckoutRequest;
import com.pricematrix.dto.CheckoutResponse;
import com.pricematrix.dto.CouponStatus;
import com.pricematrix.exception.CouponExpiredException;
import com.pricematrix.exception.CouponInactiveException;
import com.pricematrix.exception.CouponQuotaExhaustedException;
import com.pricematrix.exception.OrderReferenceConflictException;
import com.pricematrix.model.Coupon;
import com.pricematrix.model.CouponDiscountType;
import com.pricematrix.model.CustomerTier;
import com.pricematrix.model.PriceQuote;
import com.pricematrix.repository.CouponRedemptionRepository;
import com.pricematrix.repository.CouponRepository;
import com.pricematrix.repository.PriceQuoteRepository;
import com.pricematrix.service.CheckoutService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.RepetitionInfo;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Real MySQL 8.0 concurrency & transaction integration tests (NO H2).
 * Test methods intentionally do NOT use @Transactional so each thread runs in its own real DB transaction.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Testcontainers
class CheckoutConcurrencyIT {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.0");

    @Autowired
    private CheckoutService checkoutService;

    @Autowired
    private CouponRepository couponRepository;

    @Autowired
    private CouponRedemptionRepository couponRedemptionRepository;

    @Autowired
    private PriceQuoteRepository priceQuoteRepository;

    @RepeatedTest(10)
    void fiftyThreadsAgainstFiveUseCouponAllowExactlyFiveSuccesses(RepetitionInfo repetition) throws Exception {
        String runTag = "R" + repetition.getCurrentRepetition() + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String couponCode = "CONC5-" + runTag;
        Coupon coupon = couponRepository.saveAndFlush(new Coupon(
                couponCode, CouponDiscountType.FLAT, new BigDecimal("2000.00"), 5, null, true
        ));

        int totalThreads = 50;
        ExecutorService executor = Executors.newFixedThreadPool(totalThreads);
        CountDownLatch ready = new CountDownLatch(totalThreads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(totalThreads);

        AtomicInteger succeeded = new AtomicInteger();
        AtomicInteger exhausted = new AtomicInteger();
        List<Throwable> unexpected = Collections.synchronizedList(new ArrayList<>());

        try {
            for (int i = 0; i < totalThreads; i++) {
                final int idx = i;
                executor.submit(() -> {
                    ready.countDown();
                    try {
                        start.await();
                        CheckoutRequest request = new CheckoutRequest(
                                "ORD-C5-" + runTag + "-" + idx,
                                "CUST-" + idx,
                                120,
                                new BigDecimal("833.333333"),
                                CustomerTier.STANDARD,
                                couponCode
                        );
                        CheckoutResponse response = checkoutService.checkout(request);
                        assertThat(response.finalPayableAmount()).isEqualByComparingTo("88000.00");
                        assertThat(response.totalDiscount()).isEqualByComparingTo("12000.00");
                        assertThat(response.couponConsumed()).isTrue();
                        succeeded.incrementAndGet();
                    } catch (CouponQuotaExhaustedException ex) {
                        exhausted.incrementAndGet();
                    } catch (Throwable t) {
                        unexpected.add(t);
                    } finally {
                        done.countDown();
                    }
                });
            }

            assertThat(ready.await(15, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();
        } finally {
            executor.shutdownNow();
        }

        Coupon reloaded = couponRepository.findByCode(couponCode).orElseThrow();
        long redemptions = couponRedemptionRepository.countByCouponId(coupon.getId());

        System.out.printf(
                "[TEST1 Run %02d/10] code=%s succeeded=%d exhausted=%d unexpected=%d currentUses=%d redemptions=%d%n",
                repetition.getCurrentRepetition(), couponCode,
                succeeded.get(), exhausted.get(), unexpected.size(),
                reloaded.getCurrentUses(), redemptions
        );

        assertThat(unexpected).isEmpty();
        assertThat(succeeded.get()).isEqualTo(5);
        assertThat(exhausted.get()).isEqualTo(45);
        assertThat(reloaded.getCurrentUses()).isEqualTo(5);
        assertThat(redemptions).isEqualTo(5);
    }

    @RepeatedTest(10)
    void twentyParallelCallsWithSameOrderReferenceConsumeCouponOnce(RepetitionInfo repetition) throws Exception {
        String runTag = "D" + repetition.getCurrentRepetition() + "-" + UUID.randomUUID().toString().substring(0, 6).toUpperCase();
        String couponCode = "IDEM-" + runTag;
        String orderRef = "ORD-SAME-" + runTag;
        Coupon coupon = couponRepository.saveAndFlush(new Coupon(
                couponCode, CouponDiscountType.FLAT, new BigDecimal("2000.00"), 5, null, true
        ));

        int totalThreads = 20;
        ExecutorService executor = Executors.newFixedThreadPool(totalThreads);
        CountDownLatch ready = new CountDownLatch(totalThreads);
        CountDownLatch start = new CountDownLatch(1);
        CountDownLatch done = new CountDownLatch(totalThreads);

        AtomicInteger okResponses = new AtomicInteger();
        AtomicInteger conflictResponses = new AtomicInteger();
        Set<Long> returnedQuoteIds = ConcurrentHashMap.newKeySet();
        List<Throwable> unexpected = Collections.synchronizedList(new ArrayList<>());

        try {
            for (int i = 0; i < totalThreads; i++) {
                executor.submit(() -> {
                    ready.countDown();
                    try {
                        start.await();
                        CheckoutRequest request = new CheckoutRequest(
                                orderRef,
                                "CUST-SAME",
                                120,
                                new BigDecimal("833.333333"),
                                CustomerTier.STANDARD,
                                couponCode
                        );
                        CheckoutResponse response = checkoutService.checkout(request);
                        returnedQuoteIds.add(response.quoteId());
                        okResponses.incrementAndGet();
                    } catch (OrderReferenceConflictException ex) {
                        conflictResponses.incrementAndGet();
                    } catch (Throwable t) {
                        unexpected.add(t);
                    } finally {
                        done.countDown();
                    }
                });
            }

            assertThat(ready.await(15, TimeUnit.SECONDS)).isTrue();
            start.countDown();
            assertThat(done.await(30, TimeUnit.SECONDS)).isTrue();
        } finally {
            executor.shutdownNow();
        }

        Coupon reloaded = couponRepository.findByCode(couponCode).orElseThrow();
        long redemptions = couponRedemptionRepository.countByCouponId(coupon.getId());
        boolean quoteExists = priceQuoteRepository.findByOrderReference(orderRef).isPresent();
        boolean redemptionExists = couponRedemptionRepository.findByOrderReference(orderRef).isPresent();

        System.out.printf(
                "[TEST2 Run %02d/10] orderRef=%s ok=%d conflicts=%d unexpected=%d uniqueQuoteIds=%d currentUses=%d redemptions=%d%n",
                repetition.getCurrentRepetition(), orderRef,
                okResponses.get(), conflictResponses.get(), unexpected.size(),
                returnedQuoteIds.size(), reloaded.getCurrentUses(), redemptions
        );

        assertThat(unexpected).isEmpty();
        assertThat(okResponses.get() + conflictResponses.get()).isEqualTo(totalThreads);
        assertThat(okResponses.get()).isGreaterThanOrEqualTo(1);
        assertThat(returnedQuoteIds).hasSize(1);
        assertThat(reloaded.getCurrentUses()).isEqualTo(1);
        assertThat(redemptions).isEqualTo(1);
        assertThat(quoteExists).isTrue();
        assertThat(redemptionExists).isTrue();
    }

    @Test
    void checkoutWithoutCouponSavesQuote() {
        String orderRef = "ORD-NOCOUPON-" + UUID.randomUUID().toString().substring(0, 8);
        CheckoutResponse response = checkoutService.checkout(new CheckoutRequest(
                orderRef, "CUST-PLAIN", 100, new BigDecimal("100.00"), CustomerTier.STANDARD, null
        ));

        assertThat(response.quoteId()).isNotNull();
        assertThat(response.baseSubtotal()).isEqualByComparingTo("10000.00");
        assertThat(response.totalDiscount()).isEqualByComparingTo("1000.00");
        assertThat(response.finalPayableAmount()).isEqualByComparingTo("9000.00");
        assertThat(response.couponConsumed()).isFalse();
        assertThat(response.couponStatus()).isEqualTo(CouponStatus.NONE);

        PriceQuote saved = priceQuoteRepository.findByOrderReference(orderRef).orElseThrow();
        assertThat(saved.isCouponConsumed()).isFalse();
        assertThat(saved.getCoupon()).isNull();
    }

    @Test
    void idempotencySamePayloadReplaysAndDifferentPayloadThrows409() {
        String tag = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String couponCode = "IDEMP-" + tag;
        String orderRef = "ORD-IDEMP-" + tag;
        couponRepository.saveAndFlush(new Coupon(
                couponCode, CouponDiscountType.FLAT, new BigDecimal("1000.00"), 5, null, true
        ));

        CheckoutRequest firstReq = new CheckoutRequest(
                orderRef, "CUST-1", 10, new BigDecimal("1000.00"), CustomerTier.STANDARD, couponCode
        );
        CheckoutResponse first = checkoutService.checkout(firstReq);
        assertThat(first.replayed()).isFalse();
        assertThat(first.couponConsumed()).isTrue();

        // Same payload with equivalent BigDecimal scale (1000 vs 1000.00) and lowercase coupon
        CheckoutRequest replayReq = new CheckoutRequest(
                orderRef, "CUST-1", 10, new BigDecimal("1000"), CustomerTier.STANDARD, couponCode.toLowerCase()
        );
        CheckoutResponse replay = checkoutService.checkout(replayReq);
        assertThat(replay.replayed()).isTrue();
        assertThat(replay.quoteId()).isEqualTo(first.quoteId());
        assertThat(couponRepository.findByCode(couponCode).orElseThrow().getCurrentUses()).isEqualTo(1);

        // Different payload -> 409 Conflict
        CheckoutRequest conflictingReq = new CheckoutRequest(
                orderRef, "CUST-1", 11, new BigDecimal("1000.00"), CustomerTier.STANDARD, couponCode
        );
        assertThatThrownBy(() -> checkoutService.checkout(conflictingReq))
                .isInstanceOf(OrderReferenceConflictException.class);
        assertThat(couponRepository.findByCode(couponCode).orElseThrow().getCurrentUses()).isEqualTo(1);
    }

    @Test
    void vipCapTrimmedCouponSavesQuoteWithoutConsumingCoupon() {
        String tag = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String couponCode = "VIPZERO-" + tag;
        String orderRef = "ORD-VIP-" + tag;
        Coupon coupon = couponRepository.saveAndFlush(new Coupon(
                couponCode, CouponDiscountType.FLAT, new BigDecimal("2000.00"), 5, null, true
        ));

        CheckoutResponse response = checkoutService.checkout(new CheckoutRequest(
                orderRef, "CUST-VIP", 120, new BigDecimal("833.333333"), CustomerTier.VIP, couponCode
        ));

        assertThat(response.totalDiscount()).isEqualByComparingTo("15000.00");
        assertThat(response.finalPayableAmount()).isEqualByComparingTo("85000.00");
        assertThat(response.couponConsumed()).isFalse();
        assertThat(response.couponStatus()).isEqualTo(CouponStatus.NOT_CONSUMED_CAP);
        assertThat(response.message()).contains(couponCode).contains("0.00");

        assertThat(couponRepository.findByCode(couponCode).orElseThrow().getCurrentUses()).isZero();
        assertThat(couponRedemptionRepository.countByCouponId(coupon.getId())).isZero();
        assertThat(priceQuoteRepository.findByOrderReference(orderRef)).isPresent();
    }

    @Test
    void expiredOrInactiveCouponRollsBackEverything() {
        String tag = UUID.randomUUID().toString().substring(0, 8).toUpperCase();
        String expiredCode = "EXP-" + tag;
        String inactiveCode = "INA-" + tag;
        String expOrderRef = "ORD-EXP-" + tag;
        String inaOrderRef = "ORD-INA-" + tag;

        couponRepository.saveAndFlush(new Coupon(
                expiredCode, CouponDiscountType.FLAT, new BigDecimal("500.00"), 5,
                Instant.now().minusSeconds(60), true
        ));
        couponRepository.saveAndFlush(new Coupon(
                inactiveCode, CouponDiscountType.FLAT, new BigDecimal("500.00"), 5,
                null, false
        ));

        assertThatThrownBy(() -> checkoutService.checkout(new CheckoutRequest(
                expOrderRef, "CUST-1", 10, new BigDecimal("100.00"), CustomerTier.STANDARD, expiredCode
        ))).isInstanceOf(CouponExpiredException.class);
        assertThat(priceQuoteRepository.findByOrderReference(expOrderRef)).isEmpty();
        assertThat(couponRepository.findByCode(expiredCode).orElseThrow().getCurrentUses()).isZero();

        assertThatThrownBy(() -> checkoutService.checkout(new CheckoutRequest(
                inaOrderRef, "CUST-1", 10, new BigDecimal("100.00"), CustomerTier.STANDARD, inactiveCode
        ))).isInstanceOf(CouponInactiveException.class);
        assertThat(priceQuoteRepository.findByOrderReference(inaOrderRef)).isEmpty();
        assertThat(couponRepository.findByCode(inactiveCode).orElseThrow().getCurrentUses()).isZero();
    }
}
