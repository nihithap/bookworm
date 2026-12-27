-- =====================================================================
-- 006_reviews.sql
-- Review context
--   * review, review_moderation (append-only)
--   * derived rating summary (materialized view)
-- Depends on: 001_users.sql
-- book_id / member_id / order_id are logical references (no FK).
-- =====================================================================

BEGIN;

CREATE TABLE review.review (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    book_id    uuid         NOT NULL,                   -- logical ref -> catalog.book
    member_id  uuid         NOT NULL,                   -- logical ref -> identity.member
    order_id   uuid,                                    -- logical ref -> ordering.customer_order; NOT NULL = verified purchase
    rating     smallint     NOT NULL,
    title      varchar(200),
    body       text,
    status     varchar(25)  NOT NULL DEFAULT 'PENDING_MODERATION',
    CONSTRAINT pk_review PRIMARY KEY (id),
    CONSTRAINT ck_review_rating CHECK (rating BETWEEN 1 AND 5),
    CONSTRAINT ck_review_status CHECK (status IN ('PENDING_MODERATION','PUBLISHED','REJECTED','REMOVED'))
);
CREATE UNIQUE INDEX uq_review_book_member ON review.review (book_id, member_id) WHERE NOT is_deleted;
CREATE INDEX ix_review_book ON review.review (book_id, status, created_at DESC) WHERE NOT is_deleted;
CREATE INDEX ix_review_member ON review.review (member_id, created_at DESC) WHERE NOT is_deleted;
CREATE INDEX ix_review_order_id ON review.review (order_id) WHERE order_id IS NOT NULL AND NOT is_deleted;
CREATE INDEX ix_review_moderation_queue ON review.review (created_at)
    WHERE status = 'PENDING_MODERATION' AND NOT is_deleted;

-- Append-only decision log. created_by = moderator, created_at = decision time.
CREATE TABLE review.review_moderation (
    LIKE platform.audit_base_append INCLUDING DEFAULTS,
    review_id  uuid          NOT NULL,
    decision   varchar(20)   NOT NULL,
    reason     varchar(500),
    CONSTRAINT pk_review_moderation PRIMARY KEY (id),
    CONSTRAINT fk_review_moderation_review FOREIGN KEY (review_id) REFERENCES review.review (id),
    CONSTRAINT ck_review_moderation_decision CHECK (decision IN ('APPROVED','REJECTED'))
);
CREATE INDEX ix_review_moderation_review ON review.review_moderation (review_id, created_at DESC);

-- ---------------------------------------------------------------------
-- Read model: rating average / count / histogram per book (derived data).
-- Refresh with: REFRESH MATERIALIZED VIEW CONCURRENTLY review.mv_book_rating_summary;
-- ---------------------------------------------------------------------
CREATE MATERIALIZED VIEW review.mv_book_rating_summary AS
SELECT r.book_id,
       count(*)                                   AS rating_count,
       round(avg(r.rating)::numeric, 2)           AS rating_avg,
       count(*) FILTER (WHERE r.rating = 1)       AS rating_1_count,
       count(*) FILTER (WHERE r.rating = 2)       AS rating_2_count,
       count(*) FILTER (WHERE r.rating = 3)       AS rating_3_count,
       count(*) FILTER (WHERE r.rating = 4)       AS rating_4_count,
       count(*) FILTER (WHERE r.rating = 5)       AS rating_5_count
  FROM review.review r
 WHERE r.status = 'PUBLISHED' AND NOT r.is_deleted
 GROUP BY r.book_id
WITH DATA;
CREATE UNIQUE INDEX uq_mv_book_rating_summary_book ON review.mv_book_rating_summary (book_id);

-- =====================================================================
-- Triggers (audit / version / append-only)
-- =====================================================================
CALL platform.attach_audit_triggers('review');

COMMIT;
