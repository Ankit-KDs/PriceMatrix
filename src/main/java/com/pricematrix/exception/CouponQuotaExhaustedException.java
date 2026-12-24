package com.pricematrix.exception;

public class CouponQuotaExhaustedException extends RuntimeException {

    private final String couponCode;

    public CouponQuotaExhaustedException(String couponCode) {
        super("Coupon quota exhausted: " + couponCode);
        this.couponCode = couponCode;
    }

    public String getCouponCode() {
        return couponCode;
    }
}
