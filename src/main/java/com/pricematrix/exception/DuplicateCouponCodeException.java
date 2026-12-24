package com.pricematrix.exception;

public class DuplicateCouponCodeException extends RuntimeException {

    private final String couponCode;

    public DuplicateCouponCodeException(String couponCode) {
        super("Coupon code already exists: " + couponCode);
        this.couponCode = couponCode;
    }

    public String getCouponCode() {
        return couponCode;
    }
}
