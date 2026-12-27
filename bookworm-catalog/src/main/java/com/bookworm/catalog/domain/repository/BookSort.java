package com.bookworm.catalog.domain.repository;

/** Sort orders offered by the storefront sort drop-down. An explicit {@code Pageable} sort overrides it. */
public enum BookSort {
    /** Default: newest first. There is no ranking signal in the database yet, so this equals {@link #NEWEST}. */
    RELEVANCE,
    NEWEST,
    TITLE,
    /** Lowest valid price of any matching edition, ascending. Needs {@code currencyId}. */
    PRICE_LOW_HIGH,
    /** Lowest valid price of any matching edition, descending. Needs {@code currencyId}. */
    PRICE_HIGH_LOW
}
