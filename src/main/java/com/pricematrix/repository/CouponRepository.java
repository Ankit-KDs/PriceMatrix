package com.pricematrix.repository;

import com.pricematrix.model.Coupon;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CouponRepository extends JpaRepository<Coupon, Long> {

    /**
     * Unlocked lookup for read-only flows (e.g. /api/pricing/calculate) and listings.
     * NEVER call this before {@link #findByCodeForUpdate(String)} inside a checkout transaction.
     */
    Optional<Coupon> findByCode(String code);

    /**
     * Acquires a database PESSIMISTIC_WRITE lock (SELECT ... FOR UPDATE).
     * Per RULES.md, this MUST be the FIRST time the coupon row is loaded in the transaction.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Coupon c WHERE c.code = :code")
    Optional<Coupon> findByCodeForUpdate(@Param("code") String code);
}
