package com.pricematrix.rule;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Centralized BigDecimal math helpers enforcing RULES.md:
 * scale 2, RoundingMode.HALF_UP, and compareTo-based comparisons.
 */
public final class MoneyUtils {

    public static final int SCALE = 2;
    public static final RoundingMode ROUNDING = RoundingMode.HALF_UP;
    public static final BigDecimal ZERO = BigDecimal.ZERO.setScale(SCALE, ROUNDING);
    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100");

    private MoneyUtils() {
    }

    public static BigDecimal scale(BigDecimal value) {
        if (value == null) {
            return ZERO;
        }
        return value.setScale(SCALE, ROUNDING);
    }

    public static BigDecimal multiply(BigDecimal unitPrice, int quantity) {
        return scale(unitPrice.multiply(BigDecimal.valueOf(quantity)));
    }

    public static BigDecimal percentageOf(BigDecimal baseAmount, BigDecimal ratePercent) {
        return baseAmount.multiply(ratePercent)
                .divide(ONE_HUNDRED, SCALE, ROUNDING);
    }

    public static BigDecimal min(BigDecimal a, BigDecimal b) {
        return a.compareTo(b) <= 0 ? a : b;
    }

    public static BigDecimal max(BigDecimal a, BigDecimal b) {
        return a.compareTo(b) >= 0 ? a : b;
    }

    public static boolean isZero(BigDecimal value) {
        return value.compareTo(BigDecimal.ZERO) == 0;
    }

    public static boolean isPositive(BigDecimal value) {
        return value.compareTo(BigDecimal.ZERO) > 0;
    }

    public static boolean isGreaterThan(BigDecimal a, BigDecimal b) {
        return a.compareTo(b) > 0;
    }
}
