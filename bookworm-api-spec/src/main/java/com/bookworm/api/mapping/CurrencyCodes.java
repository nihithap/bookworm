package com.bookworm.api.mapping;

import java.util.UUID;

/**
 * Resolves a currency primary key to its ISO 4217 code. Entities store {@code currencyId}; the API exposes the code.
 * Mappers receive it as a MapStruct {@code @Context} so they stay stateless and the lookup is cached by the caller
 * for the duration of one request.
 */
@FunctionalInterface
public interface CurrencyCodes {

    /**
     * @param currencyId currency primary key, never {@code null}
     * @return the three-letter ISO code, e.g. {@code INR}
     */
    String codeOf(UUID currencyId);
}
