package com.bookworm.recommendation.domain.repository;

import com.bookworm.common.persistence.BaseRepository;
import com.bookworm.recommendation.domain.model.BestsellerEntry;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Soft-deletable persistence for {@code recommendation.bestseller_entry}. */
public interface BestsellerEntryRepository extends BaseRepository<BestsellerEntry> {

    /** Unique lookup, index {@code uq_bestseller_entry_book}. */
    Optional<BestsellerEntry> findByBestsellerListIdAndBookId(UUID bestsellerListId, UUID bookId);

    /** Unique lookup, index {@code uq_bestseller_entry_book}. */
    boolean existsByBestsellerListIdAndBookId(UUID bestsellerListId, UUID bookId);

    /** Unique lookup, index {@code uq_bestseller_entry_rank}. */
    Optional<BestsellerEntry> findByBestsellerListIdAndRankValue(UUID bestsellerListId, Integer rankValue);

    /** Unique lookup, index {@code uq_bestseller_entry_rank}. */
    boolean existsByBestsellerListIdAndRankValue(UUID bestsellerListId, Integer rankValue);

    /** Index {@code ix_bestseller_entry_book_id}. */
    Page<BestsellerEntry> findByBookId(UUID bookId, Pageable pageable);

    /** Index {@code ix_bestseller_entry_book_id}. */
    List<BestsellerEntry> findByBookId(UUID bookId);
}
