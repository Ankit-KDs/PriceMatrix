package com.pricematrix.controller;

import com.pricematrix.dto.CalculatePricingRequest;
import com.pricematrix.dto.CheckoutRequest;
import com.pricematrix.dto.CheckoutResponse;
import com.pricematrix.dto.PricingCalculationResponse;
import com.pricematrix.service.CheckoutService;
import com.pricematrix.service.PricingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/pricing")
@Tag(name = "Pricing", description = "Dry-run pricing calculation and transactional checkout")
public class PricingController {

    private final PricingService pricingService;
    private final CheckoutService checkoutService;

    public PricingController(PricingService pricingService, CheckoutService checkoutService) {
        this.pricingService = pricingService;
        this.checkoutService = checkoutService;
    }

    @PostMapping("/calculate")
    @Operation(summary = "Calculate pricing breakdown (dry-run, never writes to database)")
    public ResponseEntity<PricingCalculationResponse> calculate(
            @Valid @RequestBody CalculatePricingRequest request
    ) {
        return ResponseEntity.ok(pricingService.calculate(request));
    }

    @PostMapping("/checkout")
    @Operation(summary = "Finalize order checkout (idempotent by orderReference, pessimistic coupon lock)")
    public ResponseEntity<CheckoutResponse> checkout(
            @Valid @RequestBody CheckoutRequest request
    ) {
        return ResponseEntity.ok(checkoutService.checkout(request));
    }
}
