package com.pricematrix.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

@Entity
@Table(
        name = "coupon_redemptions",
        uniqueConstraints = @UniqueConstraint(name = "uk_coupon_redemptions_order_reference", columnNames = "order_reference")
)
public class CouponRedemption {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "coupon_id", nullable = false, foreignKey = @ForeignKey(name = "fk_coupon_redemptions_coupon"))
    private Coupon coupon;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "price_quote_id", nullable = false, foreignKey = @ForeignKey(name = "fk_coupon_redemptions_price_quote"))
    private PriceQuote priceQuote;

    @Column(name = "order_reference", nullable = false, length = 100)
    private String orderReference;

    @Column(name = "customer_id", nullable = false, length = 100)
    private String customerId;

    @Column(name = "amount_deducted", nullable = false, precision = 19, scale = 2)
    private BigDecimal amountDeducted;

    @Column(name = "redeemed_at", nullable = false, updatable = false)
    private Instant redeemedAt;

    protected CouponRedemption() {
    }

    public CouponRedemption(
            Coupon coupon,
            PriceQuote priceQuote,
            String orderReference,
            String customerId,
            BigDecimal amountDeducted
    ) {
        this.coupon = coupon;
        this.priceQuote = priceQuote;
        this.orderReference = orderReference;
        this.customerId = customerId;
        this.amountDeducted = amountDeducted;
    }

    @PrePersist
    void onCreate() {
        this.redeemedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Coupon getCoupon() {
        return coupon;
    }

    public PriceQuote getPriceQuote() {
        return priceQuote;
    }

    public String getOrderReference() {
        return orderReference;
    }

    public String getCustomerId() {
        return customerId;
    }

    public BigDecimal getAmountDeducted() {
        return amountDeducted;
    }

    public Instant getRedeemedAt() {
        return redeemedAt;
    }
}
