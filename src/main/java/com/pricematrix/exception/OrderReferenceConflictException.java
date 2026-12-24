package com.pricematrix.exception;

public class OrderReferenceConflictException extends RuntimeException {

    private final String orderReference;

    public OrderReferenceConflictException(String orderReference, String message) {
        super(message);
        this.orderReference = orderReference;
    }

    public String getOrderReference() {
        return orderReference;
    }
}
