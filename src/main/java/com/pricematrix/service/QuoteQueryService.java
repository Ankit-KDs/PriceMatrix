package com.pricematrix.service;

import com.pricematrix.dto.PagedResponse;
import com.pricematrix.dto.QuoteSummaryResponse;
import com.pricematrix.repository.PriceQuoteRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class QuoteQueryService {

    private final PriceQuoteRepository priceQuoteRepository;

    public QuoteQueryService(PriceQuoteRepository priceQuoteRepository) {
        this.priceQuoteRepository = priceQuoteRepository;
    }

    @Transactional(readOnly = true)
    public PagedResponse<QuoteSummaryResponse> listNewestFirst(int page, int size) {
        PageRequest pageable = PageRequest.of(
                page,
                size,
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))
        );
        Page<QuoteSummaryResponse> results = priceQuoteRepository.findAll(pageable)
                .map(QuoteSummaryResponse::from);
        return PagedResponse.from(results);
    }
}
