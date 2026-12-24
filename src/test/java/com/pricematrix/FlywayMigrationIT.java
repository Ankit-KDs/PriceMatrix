package com.pricematrix;

import com.pricematrix.model.Coupon;
import com.pricematrix.model.CouponDiscountType;
import com.pricematrix.model.CustomerTier;
import com.pricematrix.model.PriceQuote;
import com.pricematrix.model.PricingRuleConfig;
import com.pricematrix.model.PricingRuleType;
import com.pricematrix.model.QuoteStatus;
import com.pricematrix.repository.CouponRepository;
import com.pricematrix.repository.PriceQuoteRepository;
import com.pricematrix.repository.PricingRuleRepository;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers
class FlywayMigrationIT {

    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.0");

    @LocalServerPort
    private int port;

    @Autowired
    private PricingRuleRepository pricingRuleRepository;

    @Autowired
    private CouponRepository couponRepository;

    @Autowired
    private PriceQuoteRepository priceQuoteRepository;

    @Test
    void flywaySeedsInitialRulesAndCoupon() {
        List<PricingRuleConfig> activeRules = pricingRuleRepository.findByActiveTrueOrderByPriorityOrderAsc();
        assertThat(activeRules).hasSize(3);

        PricingRuleConfig bulkRule = activeRules.get(0);
        assertThat(bulkRule.getRuleCode()).isEqualTo("BULK_100_PLUS");
        assertThat(bulkRule.getRuleType()).isEqualTo(PricingRuleType.BULK_DISCOUNT);
        assertThat(bulkRule.getMinQuantity()).isEqualTo(100);
        assertThat(bulkRule.getRatePercent()).isEqualByComparingTo("10.00");

        PricingRuleConfig tierRule = activeRules.get(1);
        assertThat(tierRule.getRuleCode()).isEqualTo("TIER_VIP");
        assertThat(tierRule.getRuleType()).isEqualTo(PricingRuleType.CUSTOMER_TIER);
        assertThat(tierRule.getCustomerTier()).isEqualTo(CustomerTier.VIP);
        assertThat(tierRule.getRatePercent()).isEqualByComparingTo("5.00");

        PricingRuleConfig capRule = activeRules.get(2);
        assertThat(capRule.getRuleCode()).isEqualTo("MAX_CAP_15");
        assertThat(capRule.getRuleType()).isEqualTo(PricingRuleType.MAX_DISCOUNT_CAP);
        assertThat(capRule.getRatePercent()).isEqualByComparingTo("15.00");

        Coupon save2000 = couponRepository.findByCode("SAVE2000").orElseThrow();
        assertThat(save2000.getDiscountType()).isEqualTo(CouponDiscountType.FLAT);
        assertThat(save2000.getDiscountValue()).isEqualByComparingTo("2000.00");
        assertThat(save2000.getMaxUses()).isEqualTo(5);
        assertThat(save2000.getCurrentUses()).isEqualTo(0);
        assertThat(save2000.isActive()).isTrue();
    }

    @Test
    void uniqueConstraintsRejectDuplicateCouponCodeAndOrderReference() {
        Coupon duplicateCoupon = new Coupon(
                "SAVE2000",
                CouponDiscountType.FLAT,
                new BigDecimal("100.00"),
                1,
                null,
                true
        );
        assertThatThrownBy(() -> couponRepository.saveAndFlush(duplicateCoupon))
                .isInstanceOf(DataIntegrityViolationException.class);

        PriceQuote first = new PriceQuote(
                "ORD-UNIQ-1",
                "CUST-1",
                CustomerTier.STANDARD,
                10,
                new BigDecimal("100.00"),
                new BigDecimal("1000.00"),
                new BigDecimal("0.00"),
                new BigDecimal("1000.00"),
                null,
                null,
                false,
                null,
                "a".repeat(64),
                "[]",
                "{}",
                QuoteStatus.CHECKED_OUT
        );
        priceQuoteRepository.saveAndFlush(first);

        PriceQuote duplicateQuote = new PriceQuote(
                "ORD-UNIQ-1",
                "CUST-2",
                CustomerTier.VIP,
                20,
                new BigDecimal("100.00"),
                new BigDecimal("2000.00"),
                new BigDecimal("100.00"),
                new BigDecimal("1900.00"),
                null,
                null,
                false,
                null,
                "b".repeat(64),
                "[]",
                "{}",
                QuoteStatus.CHECKED_OUT
        );
        assertThatThrownBy(() -> priceQuoteRepository.saveAndFlush(duplicateQuote))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void actuatorHealthAndOpenApiDocsAreAvailable() {
        RestClient client = RestClient.create("http://localhost:" + port);

        ResponseEntity<String> health = client.get()
                .uri("/actuator/health")
                .retrieve()
                .toEntity(String.class);
        assertThat(health.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(health.getBody()).contains("\"status\":\"UP\"");

        ResponseEntity<String> openApi = client.get()
                .uri("/v3/api-docs")
                .retrieve()
                .toEntity(String.class);
        assertThat(openApi.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(openApi.getBody()).contains("PriceMatrix API");
    }
}
