package com.bookworm.store.infrastructure.port;

import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.model.ActiveStatus;
import com.bookworm.contracts.port.StorePolicyPort;
import com.bookworm.store.domain.model.Store;
import com.bookworm.store.domain.model.StorePolicy;
import com.bookworm.store.domain.repository.StorePolicyRepository;
import com.bookworm.store.domain.repository.StoreRepository;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Resolves the store policy in force today. A store without a policy row effective today is a
 * configuration error, not a client error, so it surfaces as {@code INTERNAL_ERROR}.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StorePolicyPortImpl implements StorePolicyPort {

    private final StoreRepository stores;
    private final StorePolicyRepository policies;

    @Override
    public PolicyView defaultStorePolicy() {
        Store store = stores.findAll(Sort.by("code")).stream()
                .filter(s -> s.getStatus() == ActiveStatus.ACTIVE)
                .findFirst()
                .orElseThrow(() -> {
                    log.error("No ACTIVE store is configured");
                    return DomainException.of(ErrorCode.INTERNAL_ERROR, "No active store is configured");
                });
        return view(store);
    }

    @Override
    public PolicyView forStore(UUID storeId) {
        Store store = stores.findById(storeId).orElseThrow(() -> DomainException.notFound("Store"));
        return view(store);
    }

    private PolicyView view(Store store) {
        LocalDate today = LocalDate.now();
        StorePolicy p = policies.findByStoreId(store.getId()).stream()
                .filter(x -> !x.getEffectiveFrom().isAfter(today)
                        && (x.getEffectiveTo() == null || !x.getEffectiveTo().isBefore(today)))
                .max(Comparator.comparing(StorePolicy::getEffectiveFrom))
                .orElseThrow(() -> {
                    log.error("Store {} has no policy effective on {}", store.getId(), today);
                    return DomainException.of(ErrorCode.INTERNAL_ERROR, "Store policy is not configured");
                });
        return new PolicyView(store.getId(), store.getCode(), store.getDefaultCurrencyId(), p.isReturnAllowed(),
                p.getReturnWindowDays() == null ? null : p.getReturnWindowDays().intValue(),
                p.getFreeShippingThresholdAmount(), p.isCodAllowed(), p.isTaxInclusivePricing(),
                p.getMaxItemQuantityPerLine(), p.getGiftPointValueAmount(), p.getPointsEarnRate());
    }
}
