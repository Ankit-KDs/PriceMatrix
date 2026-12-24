package com.pricematrix.service;

import com.pricematrix.dto.CheckoutRequest;
import com.pricematrix.dto.CheckoutResponse;
import com.pricematrix.exception.OrderReferenceConflictException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.stereotype.Service;

/**
 * Non-transactional facade around {@link CheckoutTransactionService}.
 * When a concurrent duplicate orderReference hits the DB unique constraint inside the
 * inner transaction, the inner transaction rolls back completely and this facade resolves
 * the committed winner in a brand-new read-only transaction (replay or 409, never 500).
 */
@Service
public class CheckoutService {

    private static final Logger log = LoggerFactory.getLogger(CheckoutService.class);

    private final CheckoutTransactionService checkoutTransactionService;

    public CheckoutService(CheckoutTransactionService checkoutTransactionService) {
        this.checkoutTransactionService = checkoutTransactionService;
    }

    public CheckoutResponse checkout(CheckoutRequest request) {
        String orderReference = request.normalizedOrderReference();
        String payloadHash = request.canonicalPayloadHash();

        try {
            return checkoutTransactionService.executeCheckout(request, payloadHash);
        } catch (DataIntegrityViolationException ex) {
            log.warn("[CHECKOUT] Unique constraint race detected for orderRef={}; resolving winner",
                    orderReference);
            return checkoutTransactionService.resolveExistingCheckout(orderReference, payloadHash);
        } catch (PessimisticLockingFailureException ex) {
            log.warn("[CHECKOUT] Lock conflict detected for orderRef={}; checking committed winner",
                    orderReference);
            throw new OrderReferenceConflictException(
                    orderReference,
                    "Concurrent checkout conflict for orderReference: " + orderReference
            );
        }
    }
}
