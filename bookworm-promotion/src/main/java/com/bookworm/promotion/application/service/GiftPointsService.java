package com.bookworm.promotion.application.service;

import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.contracts.port.PromotionPorts.GiftPointsPort;
import com.bookworm.promotion.domain.model.GiftPointsAccount;
import com.bookworm.promotion.domain.model.PointsTransaction;
import com.bookworm.promotion.domain.model.PointsTransactionType;
import com.bookworm.promotion.domain.repository.GiftPointsAccountRepository;
import com.bookworm.promotion.domain.repository.PointsTransactionRepository;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Gift-points balance with a hold/spend/release life cycle per order. Every change locks the account row
 * and writes a {@link PointsTransaction}; per-order state is derived from those rows.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class GiftPointsService implements GiftPointsPort {

    private final GiftPointsAccountRepository accounts;
    private final PointsTransactionRepository transactions;

    @Override
    @Transactional(readOnly = true)
    public int available(UUID memberId) {
        return accounts.findByMemberId(memberId).map(a -> a.getBalancePoints() - a.getHeldPoints()).orElse(0);
    }

    @Override
    public void reserve(UUID memberId, UUID orderId, int points) {
        if (points <= 0) {
            return;
        }
        GiftPointsAccount account = lockOrCreate(memberId);
        if (heldForOrder(orderId) > 0) {
            return; // already reserved for this order
        }
        if (account.getBalancePoints() - account.getHeldPoints() < points) {
            throw new DomainException(ErrorCode.GIFT_POINTS_INSUFFICIENT);
        }
        account.setHeldPoints(account.getHeldPoints() + points);
        accounts.saveAndFlush(account);
        record(account, PointsTransactionType.RESERVE, points, orderId);
        log.info("Gift points reserved order={} points={}", orderId, points);
    }

    @Override
    public void redeem(UUID orderId) {
        settle(orderId, PointsTransactionType.REDEEM);
    }

    @Override
    public void release(UUID orderId) {
        settle(orderId, PointsTransactionType.RELEASE);
    }

    @Override
    public void earn(UUID memberId, UUID orderId, int points) {
        if (points <= 0) {
            return;
        }
        GiftPointsAccount account = lockOrCreate(memberId);
        boolean alreadyEarned = forOrder(orderId).stream().anyMatch(t -> t.getTxType() == PointsTransactionType.EARN);
        if (alreadyEarned) {
            return;
        }
        account.setBalancePoints(account.getBalancePoints() + points);
        accounts.saveAndFlush(account);
        record(account, PointsTransactionType.EARN, points, orderId);
        log.info("Gift points earned order={} points={}", orderId, points);
    }

    /** Closes the order's hold as REDEEM (points spent) or RELEASE (points back to available). */
    private void settle(UUID orderId, PointsTransactionType type) {
        int held = heldForOrder(orderId);
        if (held <= 0) {
            return;
        }
        UUID memberId = null;
        GiftPointsAccount account = null;
        for (PointsTransaction t : forOrder(orderId)) {
            if (t.getTxType() == PointsTransactionType.RESERVE) {
                memberId = t.getGiftPointsAccount().getMemberId();
                break;
            }
        }
        if (memberId != null) {
            account = accounts.lockByMemberId(memberId).orElse(null);
        }
        if (account == null) {
            return;
        }
        account.setHeldPoints(Math.max(0, account.getHeldPoints() - held));
        if (type == PointsTransactionType.REDEEM) {
            account.setBalancePoints(account.getBalancePoints() - held);
        }
        accounts.saveAndFlush(account);
        record(account, type, held, orderId);
        log.info("Gift points {} order={} points={}", type, orderId, held);
    }

    /** RESERVE minus REDEEM and RELEASE rows of the order. */
    private int heldForOrder(UUID orderId) {
        int held = 0;
        for (PointsTransaction t : forOrder(orderId)) {
            switch (t.getTxType()) {
                case RESERVE -> held += t.getPoints();
                case REDEEM, RELEASE -> held -= t.getPoints();
                default -> {
                }
            }
        }
        return held;
    }

    private List<PointsTransaction> forOrder(UUID orderId) {
        return transactions.findByOrderId(orderId, Pageable.unpaged()).getContent();
    }

    private GiftPointsAccount lockOrCreate(UUID memberId) {
        return accounts.lockByMemberId(memberId).orElseGet(() -> {
            GiftPointsAccount a = new GiftPointsAccount();
            a.setMemberId(memberId);
            accounts.saveAndFlush(a);
            return accounts.lockByMemberId(memberId).orElseThrow();
        });
    }

    private void record(GiftPointsAccount account, PointsTransactionType type, int points, UUID orderId) {
        PointsTransaction t = new PointsTransaction();
        t.setGiftPointsAccount(account);
        t.setTxType(type);
        t.setPoints(points);
        t.setOrderId(orderId);
        transactions.save(t);
    }
}
