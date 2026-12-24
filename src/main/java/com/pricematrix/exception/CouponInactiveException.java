package com.pricematrix.exception;

public class CouponInactiveException extends RuntimeException {

    private final String couponCode;

    public CouponInactiveException(String couponCode) {
        super("Coupon is inactive: " + couponCode);
        this.couponCode = couponCode;
    }

    public String getCouponCode() {
        return couponCode;
    }
}
