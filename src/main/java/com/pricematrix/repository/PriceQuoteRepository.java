package com.pricematrix.repository;

import com.pricematrix.model.PriceQuote;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PriceQuoteRepository extends JpaRepository<PriceQuote, Long> {

    Optional<PriceQuote> findByOrderReference(String orderReference);

    List<PriceQuote> findTop50ByOrderByCreatedAtDesc();
}
