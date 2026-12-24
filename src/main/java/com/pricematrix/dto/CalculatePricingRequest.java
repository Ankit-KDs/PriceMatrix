package com.pricematrix.dto;

import com.pricematrix.model.CustomerTier;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

public record CalculatePricingRequest(
        @NotNull(message = "quantity is required")
        @Min(value = 1, message = "quantity must be greater than 0")
        @Max(value = 1_000_000, message = "quantity must not exceed 1,000,000")
        Integer quantity,

        @NotNull(message = "unitPrice is required")
        @DecimalMin(value = "0.0001", message = "unitPrice must be greater than 0")
        @DecimalMax(value = "100000000.00", message = "unitPrice must not exceed 100,000,000.00")
        @Digits(integer = 15, fraction = 6, message = "unitPrice supports up to 15 integer digits and 6 decimal places")
        BigDecimal unitPrice,

        @NotNull(message = "customerTier is required (STANDARD or VIP)")
        CustomerTier customerTier,

        @Size(max = 64, message = "couponCode must not exceed 64 characters")
        String couponCode
) {
    public String normalizedCouponCode() {
        if (couponCode == null || couponCode.isBlank()) {
            return null;
        }
        return couponCode.trim().toUpperCase();
    }
}
