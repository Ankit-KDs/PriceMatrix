package com.pricematrix;

import com.pricematrix.controller.CouponController;
import com.pricematrix.controller.PricingController;
import com.pricematrix.controller.QuoteController;
import com.pricematrix.dto.AppliedRuleResponse;
import com.pricematrix.dto.CheckoutResponse;
import com.pricematrix.dto.CouponResponse;
import com.pricematrix.dto.CouponStatus;
import com.pricematrix.dto.PagedResponse;
import com.pricematrix.dto.PricingCalculationResponse;
import com.pricematrix.dto.QuoteSummaryResponse;
import com.pricematrix.exception.CouponExpiredException;
import com.pricematrix.exception.CouponInactiveException;
import com.pricematrix.exception.CouponNotFoundException;
import com.pricematrix.exception.CouponQuotaExhaustedException;
import com.pricematrix.exception.DuplicateCouponCodeException;
import com.pricematrix.exception.GlobalExceptionHandler;
import com.pricematrix.exception.OrderReferenceConflictException;
import com.pricematrix.model.CouponDiscountType;
import com.pricematrix.model.CustomerTier;
import com.pricematrix.model.QuoteStatus;
import com.pricematrix.service.CheckoutService;
import com.pricematrix.service.CouponService;
import com.pricematrix.service.PricingService;
import com.pricematrix.service.QuoteQueryService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = {PricingController.class, CouponController.class, QuoteController.class})
@Import(GlobalExceptionHandler.class)
class PricingApiMockMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PricingService pricingService;

    @MockitoBean
    private CheckoutService checkoutService;

    @MockitoBean
    private CouponService couponService;

    @MockitoBean
    private QuoteQueryService quoteQueryService;

    @Test
    void calculateReturnsBreakdownOnSuccess() throws Exception {
        PricingCalculationResponse response = new PricingCalculationResponse(
                new BigDecimal("100000.00"),
                List.of(
                        new AppliedRuleResponse("BULK_100_PLUS", "BULK_DISCOUNT",
                                new BigDecimal("10000.00"), new BigDecimal("10000.00"),
                                new BigDecimal("0.00"), "10.00% bulk discount"),
                        new AppliedRuleResponse("SAVE2000", "COUPON",
                                new BigDecimal("2000.00"), new BigDecimal("2000.00"),
                                new BigDecimal("0.00"), "Flat coupon SAVE2000")
                ),
                new BigDecimal("12000.00"),
                new BigDecimal("88000.00"),
                CouponStatus.APPLIED,
                "Coupon SAVE2000 applied for 2000.00 (dry run, quota not consumed)."
        );
        when(pricingService.calculate(any())).thenReturn(response);

        mockMvc.perform(post("/api/pricing/calculate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "quantity": 120,
                                  "unitPrice": 833.333333,
                                  "customerTier": "STANDARD",
                                  "couponCode": "save2000"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.baseSubtotal").value(100000.00))
                .andExpect(jsonPath("$.appliedRules.length()").value(2))
                .andExpect(jsonPath("$.totalDiscount").value(12000.00))
                .andExpect(jsonPath("$.finalPayableAmount").value(88000.00))
                .andExpect(jsonPath("$.couponStatus").value("APPLIED"))
                .andExpect(jsonPath("$.message").value("Coupon SAVE2000 applied for 2000.00 (dry run, quota not consumed)."));
    }

    @Test
    void calculateReturns400ProblemDetailForValidationErrors() throws Exception {
        mockMvc.perform(post("/api/pricing/calculate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "quantity": 0,
                                  "unitPrice": -10,
                                  "customerTier": "STANDARD"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.title").value("Validation Failed"))
                .andExpect(jsonPath("$.errors.quantity").exists())
                .andExpect(jsonPath("$.errors.unitPrice").exists());
    }

    @Test
    void calculateReturns400ProblemDetailForInvalidUpperLimitAndTier() throws Exception {
        mockMvc.perform(post("/api/pricing/calculate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "quantity": 1000001,
                                  "unitPrice": 10.00,
                                  "customerTier": "STANDARD"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.errors.quantity").exists());

        mockMvc.perform(post("/api/pricing/calculate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "quantity": 10,
                                  "unitPrice": 100.00,
                                  "customerTier": "GOLD"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.title").value("Bad Request"));
    }

    @Test
    void calculateReturns404ProblemDetailForUnknownCoupon() throws Exception {
        when(pricingService.calculate(any())).thenThrow(new CouponNotFoundException("NOPE"));

        mockMvc.perform(post("/api/pricing/calculate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "quantity": 10,
                                  "unitPrice": 100.00,
                                  "customerTier": "STANDARD",
                                  "couponCode": "NOPE"
                                }
                                """))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.title").value("Coupon Not Found"))
                .andExpect(jsonPath("$.couponCode").value("NOPE"));
    }

    @Test
    void calculateReturns409ProblemDetailForExhaustedCoupon() throws Exception {
        when(pricingService.calculate(any())).thenThrow(new CouponQuotaExhaustedException("SAVE2000"));

        mockMvc.perform(post("/api/pricing/calculate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "quantity": 10,
                                  "unitPrice": 100.00,
                                  "customerTier": "STANDARD",
                                  "couponCode": "SAVE2000"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.title").value("Coupon Quota Exhausted"))
                .andExpect(jsonPath("$.couponCode").value("SAVE2000"));
    }

    @Test
    void calculateReturns422ProblemDetailForExpiredCoupon() throws Exception {
        when(pricingService.calculate(any())).thenThrow(new CouponExpiredException("OLD100"));

        mockMvc.perform(post("/api/pricing/calculate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "quantity": 10,
                                  "unitPrice": 100.00,
                                  "customerTier": "STANDARD",
                                  "couponCode": "OLD100"
                                }
                                """))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.title").value("Coupon Expired"))
                .andExpect(jsonPath("$.couponCode").value("OLD100"));
    }

    @Test
    void calculateReturns422ProblemDetailForInactiveCoupon() throws Exception {
        when(pricingService.calculate(any())).thenThrow(new CouponInactiveException("OFF500"));

        mockMvc.perform(post("/api/pricing/calculate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "quantity": 10,
                                  "unitPrice": 100.00,
                                  "customerTier": "STANDARD",
                                  "couponCode": "OFF500"
                                }
                                """))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.title").value("Coupon Inactive"))
                .andExpect(jsonPath("$.couponCode").value("OFF500"));
    }

    @Test
    void listCouponsReturns200() throws Exception {
        when(couponService.listAll()).thenReturn(List.of(
                new CouponResponse(1L, "SAVE2000", CouponDiscountType.FLAT,
                        new BigDecimal("2000.00"), 5, 1, 4, null, true,
                        Instant.parse("2026-12-24T12:00:00Z"))
        ));

        mockMvc.perform(get("/api/coupons"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].code").value("SAVE2000"))
                .andExpect(jsonPath("$[0].remainingUses").value(4));
    }

    @Test
    void createCouponReturns201() throws Exception {
        CouponResponse created = new CouponResponse(
                2L, "WINTER500", CouponDiscountType.FLAT,
                new BigDecimal("500.00"), 10, 0, 10, null, true,
                Instant.parse("2026-12-24T12:00:00Z")
        );
        when(couponService.create(any())).thenReturn(created);

        mockMvc.perform(post("/api/coupons")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "code": "WINTER500",
                                  "discountType": "FLAT",
                                  "discountValue": 500.00,
                                  "maxUses": 10
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/coupons/WINTER500"))
                .andExpect(jsonPath("$.code").value("WINTER500"));
    }

    @Test
    void createCouponReturns409ForDuplicateCode() throws Exception {
        when(couponService.create(any())).thenThrow(new DuplicateCouponCodeException("WINTER500"));

        mockMvc.perform(post("/api/coupons")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "code": "WINTER500",
                                  "discountType": "FLAT",
                                  "discountValue": 500.00,
                                  "maxUses": 10
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.title").value("Duplicate Coupon Code"));
    }

    @Test
    void createCouponReturns400ForPercentageOver100() throws Exception {
        when(couponService.create(any()))
                .thenThrow(new IllegalArgumentException("Percentage coupon discountValue must not exceed 100.00"));

        mockMvc.perform(post("/api/coupons")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "code": "HUGE200",
                                  "discountType": "PERCENTAGE",
                                  "discountValue": 200.00,
                                  "maxUses": 5
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void listQuotesReturnsPaginatedNewestFirstAndRejectsBadSize() throws Exception {
        PagedResponse<QuoteSummaryResponse> page = new PagedResponse<>(
                List.of(new QuoteSummaryResponse(
                        10L, "ORD-10", "CUST-1", CustomerTier.VIP, 120,
                        new BigDecimal("833.33"), new BigDecimal("100000.00"),
                        new BigDecimal("15000.00"), new BigDecimal("85000.00"),
                        "SAVE2000", false, "Trimmed to 0.00 by cap", QuoteStatus.CHECKED_OUT,
                        Instant.parse("2026-12-24T12:00:00Z")
                )),
                0, 5, 1, 1, true, true
        );
        when(quoteQueryService.listNewestFirst(eq(0), eq(5))).thenReturn(page);

        mockMvc.perform(get("/api/quotes?page=0&size=5"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].orderReference").value("ORD-10"))
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(5))
                .andExpect(jsonPath("$.totalElements").value(1));

        mockMvc.perform(get("/api/quotes?page=0&size=500"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void checkoutReturns200OnSuccess() throws Exception {
        CheckoutResponse response = new CheckoutResponse(
                42L, "ORD-42", "CUST-1", CustomerTier.STANDARD, 120,
                new BigDecimal("833.333333"), new BigDecimal("100000.00"),
                List.of(), new BigDecimal("12000.00"), new BigDecimal("88000.00"),
                "SAVE2000", true, CouponStatus.APPLIED, "Checkout completed.",
                false, Instant.parse("2026-12-24T12:00:00Z")
        );
        when(checkoutService.checkout(any())).thenReturn(response);

        mockMvc.perform(post("/api/pricing/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "orderReference": "ORD-42",
                                  "customerId": "CUST-1",
                                  "quantity": 120,
                                  "unitPrice": 833.333333,
                                  "customerTier": "STANDARD",
                                  "couponCode": "SAVE2000"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quoteId").value(42))
                .andExpect(jsonPath("$.orderReference").value("ORD-42"))
                .andExpect(jsonPath("$.couponConsumed").value(true))
                .andExpect(jsonPath("$.replayed").value(false));
    }

    @Test
    void checkoutReturns400WhenOrderReferenceMissingAnd409OnConflict() throws Exception {
        mockMvc.perform(post("/api/pricing/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "customerId": "CUST-1",
                                  "quantity": 10,
                                  "unitPrice": 100.00,
                                  "customerTier": "STANDARD"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.orderReference").exists());

        when(checkoutService.checkout(any()))
                .thenThrow(new OrderReferenceConflictException("ORD-DUP", "Different payload"));

        mockMvc.perform(post("/api/pricing/checkout")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "orderReference": "ORD-DUP",
                                  "customerId": "CUST-1",
                                  "quantity": 20,
                                  "unitPrice": 100.00,
                                  "customerTier": "STANDARD"
                                }
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.title").value("Order Reference Conflict"))
                .andExpect(jsonPath("$.orderReference").value("ORD-DUP"));
    }
}
