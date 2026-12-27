package com.bookworm.review.domain.model;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.Subselect;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import java.math.BigDecimal;
import java.util.UUID;

/** Read-only projection of the materialized view {@code review.mv_book_rating_summary}. */
@Entity
@Immutable
@Subselect("select * from review.mv_book_rating_summary")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class BookRatingSummary {

    @Id
    @Column(name = "book_id")
    private UUID bookId;

    @Column(name = "rating_count")
    private Long ratingCount;

    @Column(name = "rating_avg")
    private BigDecimal ratingAvg;

    @Column(name = "rating_1_count")
    private Long rating1Count;

    @Column(name = "rating_2_count")
    private Long rating2Count;

    @Column(name = "rating_3_count")
    private Long rating3Count;

    @Column(name = "rating_4_count")
    private Long rating4Count;

    @Column(name = "rating_5_count")
    private Long rating5Count;
}
