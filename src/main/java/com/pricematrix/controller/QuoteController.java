package com.pricematrix.controller;

import com.pricematrix.dto.PagedResponse;
import com.pricematrix.dto.QuoteSummaryResponse;
import com.pricematrix.service.QuoteQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/quotes")
@Validated
@Tag(name = "Quotes", description = "Query persisted commercial price quotes")
public class QuoteController {

    private final QuoteQueryService quoteQueryService;

    public QuoteController(QuoteQueryService quoteQueryService) {
        this.quoteQueryService = quoteQueryService;
    }

    @GetMapping
    @Operation(summary = "List persisted quotes (paginated, newest first)")
    public ResponseEntity<PagedResponse<QuoteSummaryResponse>> list(
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size
    ) {
        return ResponseEntity.ok(quoteQueryService.listNewestFirst(page, size));
    }
}
