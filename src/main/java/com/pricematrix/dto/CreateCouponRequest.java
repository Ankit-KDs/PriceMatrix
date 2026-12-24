package com.pricematrix.dto;

import com.pricematrix.model.CouponDiscountType;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;

public record CreateCouponRequest(
        @NotBlank(message = "code is required")
        @Size(max = 64, message = "code must not exceed 64 characters")
        @Pattern(regexp = "^[A-Za-z0-9_-]+$", message = "code may only contain letters, digits, hyphens, and underscores")
        String code,

        @NotNull(message = "discountType is required (FLAT or PERCENTAGE)")
        CouponDiscountType discountType,

        @NotNull(message = "discountValue is required")
        @DecimalMin(value = "0.01", message = "discountValue must be greater than 0")
        @DecimalMax(value = "100000000.00", message = "discountValue must not exceed 100,000,000.00")
        @Digits(integer = 17, fraction = 2, message = "discountValue supports up to 2 decimal places")
        BigDecimal discountValue,

        @NotNull(message = "maxUses is required")
        @Min(value = 1, message = "maxUses must be at least 1")
        @Max(value = 1_000_000, message = "maxUses must not exceed 1,000,000")
        Integer maxUses,

        Instant expiresAt,

        Boolean active
) {
    public String normalizedCode() {
        return code.trim().toUpperCase();
    }

    public boolean resolvedActive() {
        return active == null || active;
    }
}
