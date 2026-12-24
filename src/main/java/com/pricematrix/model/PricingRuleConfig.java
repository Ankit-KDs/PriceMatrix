package com.pricematrix.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(
        name = "pricing_rules",
        uniqueConstraints = @UniqueConstraint(name = "uk_pricing_rules_rule_code", columnNames = "rule_code")
)
public class PricingRuleConfig {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "rule_code", nullable = false, length = 64)
    private String ruleCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "rule_type", nullable = false, length = 32)
    private PricingRuleType ruleType;

    @Column(name = "priority_order", nullable = false)
    private int priorityOrder;

    @Column(name = "rate_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal ratePercent;

    @Column(name = "min_quantity")
    private Integer minQuantity;

    @Enumerated(EnumType.STRING)
    @Column(name = "customer_tier", length = 32)
    private CustomerTier customerTier;

    @Column(name = "active", nullable = false)
    private boolean active = true;

    @Column(name = "description", length = 255)
    private String description;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected PricingRuleConfig() {
    }

    public PricingRuleConfig(
            String ruleCode,
            PricingRuleType ruleType,
            int priorityOrder,
            BigDecimal ratePercent,
            Integer minQuantity,
            CustomerTier customerTier,
            boolean active,
            String description
    ) {
        this.ruleCode = ruleCode;
        this.ruleType = ruleType;
        this.priorityOrder = priorityOrder;
        this.ratePercent = ratePercent;
        this.minQuantity = minQuantity;
        this.customerTier = customerTier;
        this.active = active;
        this.description = description;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getRuleCode() {
        return ruleCode;
    }

    public PricingRuleType getRuleType() {
        return ruleType;
    }

    public int getPriorityOrder() {
        return priorityOrder;
    }

    public BigDecimal getRatePercent() {
        return ratePercent;
    }

    public Integer getMinQuantity() {
        return minQuantity;
    }

    public CustomerTier getCustomerTier() {
        return customerTier;
    }

    public boolean isActive() {
        return active;
    }

    public String getDescription() {
        return description;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
