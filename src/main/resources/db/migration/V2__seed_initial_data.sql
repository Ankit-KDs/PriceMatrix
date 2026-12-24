-- V2: Initial seed data for commercial pricing rules and demo coupon

INSERT INTO pricing_rules (
    rule_code,
    rule_type,
    priority_order,
    rate_percent,
    min_quantity,
    customer_tier,
    active,
    description
) VALUES
    (
        'BULK_100_PLUS',
        'BULK_DISCOUNT',
        1,
        10.00,
        100,
        NULL,
        TRUE,
        'Orders with 100 or more units receive a 10% bulk discount on baseSubtotal'
    ),
    (
        'TIER_VIP',
        'CUSTOMER_TIER',
        2,
        5.00,
        NULL,
        'VIP',
        TRUE,
        'VIP customers receive a 5% tier rebate on baseSubtotal'
    ),
    (
        'MAX_CAP_15',
        'MAX_DISCOUNT_CAP',
        4,
        15.00,
        NULL,
        NULL,
        TRUE,
        'Total combined discount cannot exceed 15% of baseSubtotal'
    );

INSERT INTO coupons (
    code,
    discount_type,
    discount_value,
    max_uses,
    current_uses,
    expires_at,
    active
) VALUES (
    'SAVE2000',
    'FLAT',
    2000.00,
    5,
    0,
    NULL,
    TRUE
);
