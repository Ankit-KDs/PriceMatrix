package com.pricematrix.repository;

import com.pricematrix.model.CouponRedemption;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CouponRedemptionRepository extends JpaRepository<CouponRedemption, Long> {

    Optional<CouponRedemption> findByOrderReference(String orderReference);

    long countByCouponId(Long couponId);
}
