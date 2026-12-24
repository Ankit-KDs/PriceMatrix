package com.pricematrix.exception;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Translates domain and validation failures into RFC 9457 ProblemDetail responses.
 * Status mapping per RULES.md: 400 validation, 404 unknown coupon,
 * 409 exhausted or duplicate conflict, 422 expired or inactive coupon.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation(MethodArgumentNotValidException ex, HttpServletRequest request) {
        Map<String, String> errors = new LinkedHashMap<>();
        for (FieldError fieldError : ex.getBindingResult().getFieldErrors()) {
            errors.putIfAbsent(fieldError.getField(), fieldError.getDefaultMessage());
        }
        ProblemDetail problem = buildProblem(
                HttpStatus.BAD_REQUEST,
                "Validation Failed",
                "One or more request fields failed validation.",
                "https://pricematrix.local/errors/validation-failed",
                request
        );
        problem.setProperty("errors", errors);
        return problem;
    }

    @ExceptionHandler(HandlerMethodValidationException.class)
    public ProblemDetail handleMethodValidation(HandlerMethodValidationException ex, HttpServletRequest request) {
        return buildProblem(
                HttpStatus.BAD_REQUEST,
                "Invalid Request Parameter",
                "One or more request parameters failed validation.",
                "https://pricematrix.local/errors/validation-failed",
                request
        );
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ProblemDetail handleConstraintViolation(ConstraintViolationException ex, HttpServletRequest request) {
        return buildProblem(
                HttpStatus.BAD_REQUEST,
                "Validation Failed",
                ex.getMessage(),
                "https://pricematrix.local/errors/validation-failed",
                request
        );
    }

    @ExceptionHandler({
            HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class,
            IllegalArgumentException.class
    })
    public ProblemDetail handleBadRequest(Exception ex, HttpServletRequest request) {
        String detail = ex instanceof IllegalArgumentException
                ? ex.getMessage()
                : "Malformed request payload or unsupported enum/parameter value.";
        return buildProblem(
                HttpStatus.BAD_REQUEST,
                "Bad Request",
                detail,
                "https://pricematrix.local/errors/bad-request",
                request
        );
    }

    @ExceptionHandler(CouponNotFoundException.class)
    public ProblemDetail handleCouponNotFound(CouponNotFoundException ex, HttpServletRequest request) {
        ProblemDetail problem = buildProblem(
                HttpStatus.NOT_FOUND,
                "Coupon Not Found",
                ex.getMessage(),
                "https://pricematrix.local/errors/coupon-not-found",
                request
        );
        problem.setProperty("couponCode", ex.getCouponCode());
        return problem;
    }

    @ExceptionHandler(CouponQuotaExhaustedException.class)
    public ProblemDetail handleCouponExhausted(CouponQuotaExhaustedException ex, HttpServletRequest request) {
        ProblemDetail problem = buildProblem(
                HttpStatus.CONFLICT,
                "Coupon Quota Exhausted",
                ex.getMessage(),
                "https://pricematrix.local/errors/coupon-exhausted",
                request
        );
        problem.setProperty("couponCode", ex.getCouponCode());
        return problem;
    }

    @ExceptionHandler(DuplicateCouponCodeException.class)
    public ProblemDetail handleDuplicateCoupon(DuplicateCouponCodeException ex, HttpServletRequest request) {
        ProblemDetail problem = buildProblem(
                HttpStatus.CONFLICT,
                "Duplicate Coupon Code",
                ex.getMessage(),
                "https://pricematrix.local/errors/duplicate-coupon",
                request
        );
        problem.setProperty("couponCode", ex.getCouponCode());
        return problem;
    }

    @ExceptionHandler(OrderReferenceConflictException.class)
    public ProblemDetail handleOrderReferenceConflict(OrderReferenceConflictException ex, HttpServletRequest request) {
        ProblemDetail problem = buildProblem(
                HttpStatus.CONFLICT,
                "Order Reference Conflict",
                ex.getMessage(),
                "https://pricematrix.local/errors/order-reference-conflict",
                request
        );
        problem.setProperty("orderReference", ex.getOrderReference());
        return problem;
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail handleDataIntegrity(DataIntegrityViolationException ex, HttpServletRequest request) {
        log.warn("Database integrity violation on {}: {}", request.getRequestURI(), ex.getMostSpecificCause().getMessage());
        return buildProblem(
                HttpStatus.CONFLICT,
                "Data Conflict",
                "The request conflicts with an existing record.",
                "https://pricematrix.local/errors/data-conflict",
                request
        );
    }

    @ExceptionHandler(CouponExpiredException.class)
    public ProblemDetail handleCouponExpired(CouponExpiredException ex, HttpServletRequest request) {
        ProblemDetail problem = buildProblem(
                HttpStatus.UNPROCESSABLE_CONTENT,
                "Coupon Expired",
                ex.getMessage(),
                "https://pricematrix.local/errors/coupon-expired",
                request
        );
        problem.setProperty("couponCode", ex.getCouponCode());
        return problem;
    }

    @ExceptionHandler(CouponInactiveException.class)
    public ProblemDetail handleCouponInactive(CouponInactiveException ex, HttpServletRequest request) {
        ProblemDetail problem = buildProblem(
                HttpStatus.UNPROCESSABLE_CONTENT,
                "Coupon Inactive",
                ex.getMessage(),
                "https://pricematrix.local/errors/coupon-inactive",
                request
        );
        problem.setProperty("couponCode", ex.getCouponCode());
        return problem;
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unhandled error on {}", request.getRequestURI(), ex);
        return buildProblem(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Internal Server Error",
                "An unexpected error occurred.",
                "https://pricematrix.local/errors/internal-error",
                request
        );
    }

    private ProblemDetail buildProblem(
            HttpStatus status,
            String title,
            String detail,
            String typeUri,
            HttpServletRequest request
    ) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(title);
        problem.setType(URI.create(typeUri));
        problem.setInstance(URI.create(request.getRequestURI()));
        return problem;
    }
}
