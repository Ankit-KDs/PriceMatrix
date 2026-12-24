-- V1: Initial PriceMatrix schema (MySQL 8)
-- Rules: all money and percentage values use DECIMAL.

CREATE TABLE pricing_rules (
    id              BIGINT          NOT NULL AUTO_INCREMENT,
    rule_code       VARCHAR(64)     NOT NULL,
    rule_type       VARCHAR(32)     NOT NULL,
    priority_order  INT             NOT NULL,
    rate_percent    DECIMAL(5, 2)   NOT NULL,
    min_quantity    INT             NULL,
    customer_tier   VARCHAR(32)     NULL,
    active          BOOLEAN         NOT NULL DEFAULT TRUE,
    description     VARCHAR(255)    NULL,
    created_at      DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at      DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_pricing_rules PRIMARY KEY (id),
    CONSTRAINT uk_pricing_rules_rule_code UNIQUE (rule_code),
    CONSTRAINT chk_pricing_rules_rate CHECK (rate_percent >= 0.00 AND rate_percent <= 100.00),
    CONSTRAINT chk_pricing_rules_min_qty CHECK (min_quantity IS NULL OR min_quantity > 0)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_pricing_rules_active_priority
    ON pricing_rules (active, priority_order);

CREATE TABLE coupons (
    id              BIGINT          NOT NULL AUTO_INCREMENT,
    code            VARCHAR(64)     NOT NULL,
    discount_type   VARCHAR(32)     NOT NULL,
    discount_value  DECIMAL(19, 2)  NOT NULL,
    max_uses        INT             NOT NULL,
    current_uses    INT             NOT NULL DEFAULT 0,
    expires_at      DATETIME(6)     NULL,
    active          BOOLEAN         NOT NULL DEFAULT TRUE,
    created_at      DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at      DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_coupons PRIMARY KEY (id),
    CONSTRAINT uk_coupons_code UNIQUE (code),
    CONSTRAINT chk_coupons_value CHECK (discount_value > 0.00),
    CONSTRAINT chk_coupons_max_uses CHECK (max_uses > 0),
    CONSTRAINT chk_coupons_current_uses CHECK (current_uses >= 0 AND current_uses <= max_uses)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE price_quotes (
    id                      BIGINT          NOT NULL AUTO_INCREMENT,
    order_reference         VARCHAR(100)    NOT NULL,
    customer_id             VARCHAR(100)    NOT NULL,
    customer_tier           VARCHAR(32)     NOT NULL,
    quantity                INT             NOT NULL,
    unit_price              DECIMAL(19, 2)  NOT NULL,
    base_subtotal           DECIMAL(19, 2)  NOT NULL,
    total_discount          DECIMAL(19, 2)  NOT NULL,
    final_payable_amount    DECIMAL(19, 2)  NOT NULL,
    coupon_id               BIGINT          NULL,
    coupon_code             VARCHAR(64)     NULL,
    coupon_consumed         BOOLEAN         NOT NULL DEFAULT FALSE,
    coupon_note             VARCHAR(255)    NULL,
    request_payload_hash    VARCHAR(64)     NOT NULL,
    breakdown_json          JSON            NOT NULL,
    response_json           JSON            NOT NULL,
    status                  VARCHAR(32)     NOT NULL,
    created_at              DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_price_quotes PRIMARY KEY (id),
    CONSTRAINT uk_price_quotes_order_reference UNIQUE (order_reference),
    CONSTRAINT fk_price_quotes_coupon FOREIGN KEY (coupon_id) REFERENCES coupons (id),
    CONSTRAINT chk_price_quotes_quantity CHECK (quantity > 0),
    CONSTRAINT chk_price_quotes_unit_price CHECK (unit_price > 0.00),
    CONSTRAINT chk_price_quotes_base_subtotal CHECK (base_subtotal >= 0.00),
    CONSTRAINT chk_price_quotes_total_discount CHECK (total_discount >= 0.00),
    CONSTRAINT chk_price_quotes_final_payable CHECK (final_payable_amount >= 0.00)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_price_quotes_created_at
    ON price_quotes (created_at);

CREATE TABLE coupon_redemptions (
    id                  BIGINT          NOT NULL AUTO_INCREMENT,
    coupon_id           BIGINT          NOT NULL,
    price_quote_id      BIGINT          NOT NULL,
    order_reference     VARCHAR(100)    NOT NULL,
    customer_id         VARCHAR(100)    NOT NULL,
    amount_deducted     DECIMAL(19, 2)  NOT NULL,
    redeemed_at         DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT pk_coupon_redemptions PRIMARY KEY (id),
    CONSTRAINT uk_coupon_redemptions_order_reference UNIQUE (order_reference),
    CONSTRAINT fk_coupon_redemptions_coupon FOREIGN KEY (coupon_id) REFERENCES coupons (id),
    CONSTRAINT fk_coupon_redemptions_price_quote FOREIGN KEY (price_quote_id) REFERENCES price_quotes (id),
    CONSTRAINT chk_coupon_redemptions_amount CHECK (amount_deducted > 0.00)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE INDEX idx_coupon_redemptions_coupon_id
    ON coupon_redemptions (coupon_id);
