package com.bookworm.catalog.infrastructure.persistence;

import com.bookworm.api.mapping.CurrencyCodes;
import com.bookworm.catalog.domain.repository.CurrencyRepository;
import com.bookworm.common.error.DomainException;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Resolves a currency id to its ISO code for mappers. Currencies change rarely, so results are cached. */
@Component
@RequiredArgsConstructor
public class CurrencyCodeResolver implements CurrencyCodes {

    private final CurrencyRepository currencies;
    private final Map<UUID, String> cache = new ConcurrentHashMap<>();

    @Override
    @Transactional(readOnly = true)
    public String codeOf(UUID currencyId) {
        if (currencyId == null) {
            return null;
        }
        return cache.computeIfAbsent(currencyId, id -> currencies.findById(id)
                .orElseThrow(() -> DomainException.notFound("Currency")).getCode());
    }
}
