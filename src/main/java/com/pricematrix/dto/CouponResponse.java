package com.pricematrix.dto;

import com.pricematrix.model.Coupon;
import com.pricematrix.model.CouponDiscountType;
import java.math.BigDecimal;
import java.time.Instant;

public record CouponResponse(
        Long id,
        String code,
        CouponDiscountType discountType,
        BigDecimal discountValue,
        int maxUses,
        int currentUses,
        int remainingUses,
        Instant expiresAt,
        boolean active,
        Instant createdAt
) {
    public static CouponResponse from(Coupon coupon) {
        return new CouponResponse(
                coupon.getId(),
                coupon.getCode(),
                coupon.getDiscountType(),
                coupon.getDiscountValue(),
                coupon.getMaxUses(),
                coupon.getCurrentUses(),
                Math.max(0, coupon.getMaxUses() - coupon.getCurrentUses()),
                coupon.getExpiresAt(),
                coupon.isActive(),
                coupon.getCreatedAt()
        );
    }
}
