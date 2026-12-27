package com.bookworm.promotion.application.service;

import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.persistence.Specs;
import com.bookworm.contracts.port.PromotionPorts.CouponLine;
import com.bookworm.contracts.port.PromotionPorts.CouponPort;
import com.bookworm.contracts.port.PromotionPorts.CouponQuote;
import com.bookworm.promotion.domain.model.Coupon;
import com.bookworm.promotion.domain.model.CouponCategory;
import com.bookworm.promotion.domain.model.CouponDiscountType;
import com.bookworm.promotion.domain.model.CouponRedemption;
import com.bookworm.promotion.domain.model.CouponRedemptionStatus;
import com.bookworm.promotion.domain.model.CouponStatus;
import com.bookworm.promotion.domain.repository.CouponRedemptionRepository;
import com.bookworm.promotion.domain.repository.CouponRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Coupon rules and the redemption life cycle (RESERVED, REDEEMED, RELEASED, REVERSED). Coupons have no
 * public API; checkout calls this service through {@link CouponPort}.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class CouponService implements CouponPort {

    private static final List<CouponRedemptionStatus> COUNTED =
            List.of(CouponRedemptionStatus.RESERVED, CouponRedemptionStatus.REDEEMED);

    private final CouponRepository coupons;
    private final CouponRedemptionRepository redemptions;

    @Override
    @Transactional(readOnly = true, noRollbackFor = DomainException.class)
    public CouponQuote validate(String code, UUID memberId, UUID storeId, UUID currencyId, List<CouponLine> lines) {
        Coupon coupon = coupons.findByCodeIgnoreCase(code == null ? "" : code.trim()).orElseThrow(() -> {
            log.info("Coupon code not found member={}", memberId);
            return new DomainException(ErrorCode.COUPON_NOT_FOUND);
        });
        return evaluate(coupon, memberId, storeId, currencyId, lines);
    }

    @Override
    @Transactional(readOnly = true, noRollbackFor = DomainException.class)
    public CouponQuote revalidate(UUID couponId, UUID memberId, UUID storeId, UUID currencyId, List<CouponLine> lines) {
        Coupon coupon = coupons.findById(couponId).orElseThrow(() -> new DomainException(ErrorCode.COUPON_NOT_FOUND));
        return evaluate(coupon, memberId, storeId, currencyId, lines);
    }

    @Override
    public UUID reserve(UUID couponId, UUID memberId, UUID orderId, BigDecimal discount) {
        // The coupon row is the lock that serialises usage-limit checks for this coupon.
        Coupon coupon = coupons.lockById(couponId).orElseThrow(() -> new DomainException(ErrorCode.COUPON_NOT_FOUND));
        var existing = redemptions.findByCouponIdAndOrderId(couponId, orderId);
        if (existing.isPresent()) {
            return existing.get().getId();
        }
        checkLimits(coupon, memberId);
        CouponRedemption r = new CouponRedemption();
        r.setCoupon(coupon);
        r.setMemberId(memberId);
        r.setOrderId(orderId);
        r.setDiscountAmount(discount.setScale(2, RoundingMode.HALF_UP));
        r.setStatus(CouponRedemptionStatus.RESERVED);
        r.setReservedAt(Instant.now());
        redemptions.saveAndFlush(r);
        log.info("Coupon reserved coupon={} order={}", couponId, orderId);
        return r.getId();
    }

    @Override
    @Transactional(readOnly = true)
    public String codeOfRedemption(UUID redemptionId) {
        return redemptions.findById(redemptionId).map(r -> r.getCoupon().getCode()).orElse(null);
    }

    @Override
    public void redeem(UUID orderId) {
        for (CouponRedemption r : redemptions.findByOrderId(orderId)) {
            if (r.getStatus() == CouponRedemptionStatus.RESERVED) {
                r.setStatus(CouponRedemptionStatus.REDEEMED);
                r.setRedeemedAt(Instant.now());
                redemptions.saveAndFlush(r);
                log.info("Coupon redeemed coupon={} order={}", r.getCoupon().getId(), orderId);
            }
        }
    }

    @Override
    public void release(UUID orderId) {
        for (CouponRedemption r : redemptions.findByOrderId(orderId)) {
            CouponRedemptionStatus next = switch (r.getStatus()) {
                case RESERVED -> CouponRedemptionStatus.RELEASED;
                case REDEEMED -> CouponRedemptionStatus.REVERSED;
                default -> null;
            };
            if (next != null) {
                r.setStatus(next);
                r.setReleasedAt(Instant.now());
                redemptions.saveAndFlush(r);
                log.info("Coupon {} coupon={} order={}", next, r.getCoupon().getId(), orderId);
            }
        }
    }

    private CouponQuote evaluate(Coupon coupon, UUID memberId, UUID storeId, UUID currencyId, List<CouponLine> lines) {
        Instant now = Instant.now();
        if (coupon.getStatus() == CouponStatus.EXPIRED) {
            throw new DomainException(ErrorCode.COUPON_EXPIRED);
        }
        if (coupon.getStatus() != CouponStatus.ACTIVE) {
            throw new DomainException(ErrorCode.COUPON_NOT_ACTIVE);
        }
        if (now.isBefore(coupon.getValidFrom())) {
            throw new DomainException(ErrorCode.COUPON_NOT_YET_VALID);
        }
        if (now.isAfter(coupon.getValidTo())) {
            throw new DomainException(ErrorCode.COUPON_EXPIRED);
        }
        if (coupon.getStoreId() != null && !coupon.getStoreId().equals(storeId)) {
            throw new DomainException(ErrorCode.COUPON_NOT_APPLICABLE);
        }
        if (coupon.getCurrencyId() != null && !coupon.getCurrencyId().equals(currencyId)) {
            throw new DomainException(ErrorCode.COUPON_NOT_APPLICABLE);
        }

        Set<UUID> couponCategories = coupon.getCategories().stream()
                .map(CouponCategory::getCategoryId).collect(Collectors.toSet());
        List<CouponLine> eligible = couponCategories.isEmpty() ? lines : lines.stream()
                .filter(l -> l.categoryIds().stream().anyMatch(couponCategories::contains)).toList();
        if (eligible.isEmpty()) {
            throw new DomainException(ErrorCode.COUPON_NOT_APPLICABLE);
        }
        BigDecimal subtotal = eligible.stream().map(CouponLine::lineTotal).reduce(BigDecimal.ZERO, BigDecimal::add);

        if (coupon.getMinOrderAmount() != null && subtotal.compareTo(coupon.getMinOrderAmount()) < 0) {
            Map<String, Object> meta = new HashMap<>();
            meta.put("shortfall", coupon.getMinOrderAmount().subtract(subtotal).setScale(2, RoundingMode.HALF_UP));
            throw new DomainException(ErrorCode.COUPON_MIN_ORDER_NOT_MET,
                    ErrorCode.COUPON_MIN_ORDER_NOT_MET.defaultMessage(), meta);
        }
        checkLimits(coupon, memberId);

        BigDecimal discount = BigDecimal.ZERO;
        boolean freeShipping = false;
        if (coupon.getDiscountType() == CouponDiscountType.FREE_SHIPPING) {
            freeShipping = true;
        } else {
            BigDecimal value = coupon.getDiscountValue() == null ? BigDecimal.ZERO : coupon.getDiscountValue();
            discount = coupon.getDiscountType() == CouponDiscountType.PERCENT
                    ? subtotal.multiply(value).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP)
                    : value;
            if (coupon.getMaxDiscountAmount() != null) {
                discount = discount.min(coupon.getMaxDiscountAmount());
            }
            discount = discount.min(subtotal).setScale(2, RoundingMode.HALF_UP);
        }
        return new CouponQuote(coupon.getId(), coupon.getCode(), coupon.getDescription(), discount, freeShipping);
    }

    private void checkLimits(Coupon coupon, UUID memberId) {
        if (coupon.getGlobalUsageLimit() != null
                && redemptions.count(Specs.<CouponRedemption>eq("coupon.id", coupon.getId())
                .and(Specs.in("status", COUNTED))) >= coupon.getGlobalUsageLimit()) {
            throw new DomainException(ErrorCode.COUPON_USAGE_LIMIT_REACHED);
        }
        if (coupon.getPerMemberUsageLimit() != null
                && redemptions.count(Specs.<CouponRedemption>eq("coupon.id", coupon.getId())
                .and(Specs.eq("memberId", memberId)).and(Specs.in("status", COUNTED)))
                >= coupon.getPerMemberUsageLimit()) {
            throw new DomainException(ErrorCode.COUPON_MEMBER_LIMIT_REACHED);
        }
    }
}
