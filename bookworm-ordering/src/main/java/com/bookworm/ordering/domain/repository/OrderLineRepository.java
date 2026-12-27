package com.bookworm.ordering.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.ordering.domain.model.OrderLine;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code ordering.order_line}. */
public interface OrderLineRepository extends BaseRepository<OrderLine> {

    /** Unique lookup, index {@code uq_order_line_number}. */
    Optional<OrderLine> findByCustomerOrderIdAndLineNumber(UUID customerOrderId, Short lineNumber);

    /** Unique lookup, index {@code uq_order_line_number}. */
    boolean existsByCustomerOrderIdAndLineNumber(UUID customerOrderId, Short lineNumber);

    /** Index {@code ix_order_line_book_id}. */
    Page<OrderLine> findByBookId(UUID bookId, Pageable pageable);

    /** Index {@code ix_order_line_book_id}. */
    List<OrderLine> findByBookId(UUID bookId);

    /** Index {@code ix_order_line_edition_id}. */
    Page<OrderLine> findByEditionId(UUID editionId, Pageable pageable);

    /** Index {@code ix_order_line_edition_id}. */
    List<OrderLine> findByEditionId(UUID editionId);
}
