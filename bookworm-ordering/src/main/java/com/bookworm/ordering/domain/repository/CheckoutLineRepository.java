package com.bookworm.ordering.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.ordering.domain.model.CheckoutLine;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code ordering.checkout_line}. */
public interface CheckoutLineRepository extends BaseRepository<CheckoutLine> {

    /** Unique lookup, index {@code uq_checkout_line}. */
    Optional<CheckoutLine> findByCheckoutSessionIdAndEditionId(UUID checkoutSessionId, UUID editionId);

    /** Unique lookup, index {@code uq_checkout_line}. */
    boolean existsByCheckoutSessionIdAndEditionId(UUID checkoutSessionId, UUID editionId);

    /** Index {@code ix_checkout_line_edition_id}. */
    Page<CheckoutLine> findByEditionId(UUID editionId, Pageable pageable);

    /** Index {@code ix_checkout_line_edition_id}. */
    List<CheckoutLine> findByEditionId(UUID editionId);
}
