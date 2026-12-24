package com.pricematrix.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.Instant;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(
        name = "price_quotes",
        uniqueConstraints = @UniqueConstraint(name = "uk_price_quotes_order_reference", columnNames = "order_reference")
)
public class PriceQuote {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "order_reference", nullable = false, length = 100)
    private String orderReference;

    @Column(name = "customer_id", nullable = false, length = 100)
    private String customerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "customer_tier", nullable = false, length = 32)
    private CustomerTier customerTier;

    @Column(name = "quantity", nullable = false)
    private int quantity;

    @Column(name = "unit_price", nullable = false, precision = 19, scale = 2)
    private BigDecimal unitPrice;

    @Column(name = "base_subtotal", nullable = false, precision = 19, scale = 2)
    private BigDecimal baseSubtotal;

    @Column(name = "total_discount", nullable = false, precision = 19, scale = 2)
    private BigDecimal totalDiscount;

    @Column(name = "final_payable_amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal finalPayableAmount;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "coupon_id", foreignKey = @ForeignKey(name = "fk_price_quotes_coupon"))
    private Coupon coupon;

    @Column(name = "coupon_code", length = 64)
    private String couponCode;

    @Column(name = "coupon_consumed", nullable = false)
    private boolean couponConsumed;

    @Column(name = "coupon_note", length = 255)
    private String couponNote;

    @Column(name = "request_payload_hash", nullable = false, length = 64)
    private String requestPayloadHash;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "breakdown_json", nullable = false, columnDefinition = "json")
    private String breakdownJson;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "response_json", nullable = false, columnDefinition = "json")
    private String responseJson;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 32)
    private QuoteStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected PriceQuote() {
    }

    public PriceQuote(
            String orderReference,
            String customerId,
            CustomerTier customerTier,
            int quantity,
            BigDecimal unitPrice,
            BigDecimal baseSubtotal,
            BigDecimal totalDiscount,
            BigDecimal finalPayableAmount,
            Coupon coupon,
            String couponCode,
            boolean couponConsumed,
            String couponNote,
            String requestPayloadHash,
            String breakdownJson,
            String responseJson,
            QuoteStatus status
    ) {
        this.orderReference = orderReference;
        this.customerId = customerId;
        this.customerTier = customerTier;
        this.quantity = quantity;
        this.unitPrice = unitPrice;
        this.baseSubtotal = baseSubtotal;
        this.totalDiscount = totalDiscount;
        this.finalPayableAmount = finalPayableAmount;
        this.coupon = coupon;
        this.couponCode = couponCode;
        this.couponConsumed = couponConsumed;
        this.couponNote = couponNote;
        this.requestPayloadHash = requestPayloadHash;
        this.breakdownJson = breakdownJson;
        this.responseJson = responseJson;
        this.status = status;
    }

    @PrePersist
    void onCreate() {
        this.createdAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getOrderReference() {
        return orderReference;
    }

    public String getCustomerId() {
        return customerId;
    }

    public CustomerTier getCustomerTier() {
        return customerTier;
    }

    public int getQuantity() {
        return quantity;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public BigDecimal getBaseSubtotal() {
        return baseSubtotal;
    }

    public BigDecimal getTotalDiscount() {
        return totalDiscount;
    }

    public BigDecimal getFinalPayableAmount() {
        return finalPayableAmount;
    }

    public Coupon getCoupon() {
        return coupon;
    }

    public String getCouponCode() {
        return couponCode;
    }

    public boolean isCouponConsumed() {
        return couponConsumed;
    }

    public String getCouponNote() {
        return couponNote;
    }

    public String getRequestPayloadHash() {
        return requestPayloadHash;
    }

    public String getBreakdownJson() {
        return breakdownJson;
    }

    public String getResponseJson() {
        return responseJson;
    }

    public void setResponseJson(String responseJson) {
        this.responseJson = responseJson;
    }

    public QuoteStatus getStatus() {
        return status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
