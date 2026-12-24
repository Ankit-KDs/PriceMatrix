package com.pricematrix.service;

import com.pricematrix.dto.CouponResponse;
import com.pricematrix.dto.CreateCouponRequest;
import com.pricematrix.exception.DuplicateCouponCodeException;
import com.pricematrix.model.Coupon;
import com.pricematrix.model.CouponDiscountType;
import com.pricematrix.repository.CouponRepository;
import com.pricematrix.rule.MoneyUtils;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CouponService {

    private static final BigDecimal ONE_HUNDRED = new BigDecimal("100.00");

    private final CouponRepository couponRepository;

    public CouponService(CouponRepository couponRepository) {
        this.couponRepository = couponRepository;
    }

    @Transactional(readOnly = true)
    public List<CouponResponse> listAll() {
        return couponRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt", "id")).stream()
                .map(CouponResponse::from)
                .toList();
    }

    @Transactional
    public CouponResponse create(CreateCouponRequest request) {
        String code = request.normalizedCode();
        BigDecimal value = MoneyUtils.scale(request.discountValue());

        if (request.discountType() == CouponDiscountType.PERCENTAGE
                && MoneyUtils.isGreaterThan(value, ONE_HUNDRED)) {
            throw new IllegalArgumentException("Percentage coupon discountValue must not exceed 100.00");
        }

        if (couponRepository.findByCode(code).isPresent()) {
            throw new DuplicateCouponCodeException(code);
        }

        Coupon coupon = new Coupon(
                code,
                request.discountType(),
                value,
                request.maxUses(),
                request.expiresAt(),
                request.resolvedActive()
        );

        try {
            Coupon saved = couponRepository.saveAndFlush(coupon);
            return CouponResponse.from(saved);
        } catch (DataIntegrityViolationException ex) {
            throw new DuplicateCouponCodeException(code);
        }
    }
}
