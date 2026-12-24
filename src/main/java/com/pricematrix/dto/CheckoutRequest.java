package com.pricematrix.dto;

import com.pricematrix.model.CustomerTier;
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
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

public record CheckoutRequest(
        @NotBlank(message = "orderReference is required")
        @Size(max = 100, message = "orderReference must not exceed 100 characters")
        @Pattern(regexp = "^[A-Za-z0-9._:-]+$",
                message = "orderReference may only contain letters, digits, dots, underscores, colons, and hyphens")
        String orderReference,

        @NotBlank(message = "customerId is required")
        @Size(max = 100, message = "customerId must not exceed 100 characters")
        String customerId,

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
    public String normalizedOrderReference() {
        return orderReference.trim();
    }

    public String normalizedCustomerId() {
        return customerId.trim();
    }

    public String normalizedCouponCode() {
        if (couponCode == null || couponCode.isBlank()) {
            return null;
        }
        return couponCode.trim().toUpperCase();
    }

    /**
     * Canonical SHA-256 fingerprint of the normalized checkout payload for idempotency checks.
     * BigDecimal trailing zeros are stripped so 100 and 100.00 produce the exact same hash.
     */
    public String canonicalPayloadHash() {
        String normalizedPrice = unitPrice.compareTo(BigDecimal.ZERO) == 0
                ? "0"
                : unitPrice.stripTrailingZeros().toPlainString();
        String coupon = normalizedCouponCode() == null ? "" : normalizedCouponCode();
        String canonical = String.join("|",
                normalizedCustomerId(),
                customerTier.name(),
                quantity.toString(),
                normalizedPrice,
                coupon
        );
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(canonical.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 algorithm not available", ex);
        }
    }
}
