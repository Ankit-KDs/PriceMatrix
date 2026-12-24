package com.pricematrix.exception;

public class CouponExpiredException extends RuntimeException {

    private final String couponCode;

    public CouponExpiredException(String couponCode) {
        super("Coupon has expired: " + couponCode);
        this.couponCode = couponCode;
    }

    public String getCouponCode() {
        return couponCode;
    }
}
