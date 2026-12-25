package com.pricematrix.repository;

import com.pricematrix.model.Coupon;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CouponRepository extends JpaRepository<Coupon, Long> {

    /**
     * Unlocked lookup for read-only flows (e.g. /api/pricing/calculate) and listings.
     * NEVER call this before {@link #findByCodeForUpdate(String)} inside a checkout transaction.
     */
    Optional<Coupon> findByCode(String code);

    /**
     * Acquires a database row-level write lock using plain SQL {@code FOR UPDATE}.
     * Uses a native query (without {@code @Lock(PESSIMISTIC_WRITE)}) so Hibernate does not
     * append {@code OF <alias>}, which is unsupported by TiDB Cloud.
     * Per RULES.md, this MUST be the FIRST time the coupon row is loaded in the transaction.
     */
    @Query(value = "SELECT * FROM coupons WHERE code = :code FOR UPDATE", nativeQuery = true)
    Optional<Coupon> findByCodeForUpdate(@Param("code") String code);
}
