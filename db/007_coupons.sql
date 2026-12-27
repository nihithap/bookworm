-- =====================================================================
-- 007_coupons.sql
-- Promotion context
--   * coupons, applicable categories, redemptions
--   * gift-points account + points ledger (append-only)
-- Depends on: 001_users.sql
-- member_id / order_id / category_id / store_id are logical references (no FK).
-- =====================================================================

BEGIN;

CREATE TABLE promotion.coupon (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    code                    citext        NOT NULL,
    description             varchar(300),
    discount_type           varchar(15)   NOT NULL,
    discount_value          numeric(12,2),
    max_discount_amount     numeric(12,2),
    min_order_amount        numeric(12,2),
    currency_id             uuid,
    valid_from              timestamptz   NOT NULL,
    valid_to                timestamptz   NOT NULL,
    global_usage_limit      int,
    per_member_usage_limit  int,
    store_id                uuid,                       -- logical ref -> store.store (NULL = all stores)
    status                  varchar(15)   NOT NULL DEFAULT 'DRAFT',
    CONSTRAINT pk_coupon PRIMARY KEY (id),
    CONSTRAINT fk_coupon_currency FOREIGN KEY (currency_id) REFERENCES ref.currency (id),
    CONSTRAINT ck_coupon_type CHECK (discount_type IN ('PERCENT','FLAT','FREE_SHIPPING')),
    CONSTRAINT ck_coupon_status CHECK (status IN ('DRAFT','ACTIVE','INACTIVE','EXPIRED','EXHAUSTED')),
    CONSTRAINT ck_coupon_period CHECK (valid_to > valid_from),
    CONSTRAINT ck_coupon_amounts CHECK (
        (max_discount_amount IS NULL OR max_discount_amount >= 0)
        AND (min_order_amount IS NULL OR min_order_amount >= 0)),
    CONSTRAINT ck_coupon_limits CHECK (
        (global_usage_limit IS NULL OR global_usage_limit > 0)
        AND (per_member_usage_limit IS NULL OR per_member_usage_limit > 0)),
    CONSTRAINT ck_coupon_value CHECK (
        (discount_type = 'FREE_SHIPPING' AND discount_value IS NULL)
        OR (discount_type = 'PERCENT' AND discount_value > 0 AND discount_value <= 100)
        OR (discount_type = 'FLAT' AND discount_value > 0 AND currency_id IS NOT NULL))
);
CREATE UNIQUE INDEX uq_coupon_code ON promotion.coupon (code) WHERE NOT is_deleted;
CREATE INDEX ix_coupon_currency_id ON promotion.coupon (currency_id) WHERE currency_id IS NOT NULL AND NOT is_deleted;
CREATE INDEX ix_coupon_store_id ON promotion.coupon (store_id) WHERE store_id IS NOT NULL AND NOT is_deleted;
CREATE INDEX ix_coupon_active_window ON promotion.coupon (status, valid_from, valid_to) WHERE NOT is_deleted;

CREATE TABLE promotion.coupon_category (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    coupon_id    uuid NOT NULL,
    category_id  uuid NOT NULL,                         -- logical ref -> catalog.category
    CONSTRAINT pk_coupon_category PRIMARY KEY (id),
    CONSTRAINT fk_coupon_category_coupon FOREIGN KEY (coupon_id) REFERENCES promotion.coupon (id)
);
CREATE UNIQUE INDEX uq_coupon_category ON promotion.coupon_category (coupon_id, category_id) WHERE NOT is_deleted;
CREATE INDEX ix_coupon_category_category_id ON promotion.coupon_category (category_id) WHERE NOT is_deleted;

CREATE TABLE promotion.coupon_redemption (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    coupon_id        uuid          NOT NULL,
    member_id        uuid          NOT NULL,            -- logical ref -> identity.member
    order_id         uuid          NOT NULL,            -- logical ref -> ordering.customer_order
    discount_amount  numeric(12,2) NOT NULL,
    status           varchar(10)   NOT NULL DEFAULT 'RESERVED',
    reserved_at      timestamptz   NOT NULL DEFAULT now(),
    redeemed_at      timestamptz,
    released_at      timestamptz,
    CONSTRAINT pk_coupon_redemption PRIMARY KEY (id),
    CONSTRAINT fk_coupon_redemption_coupon FOREIGN KEY (coupon_id) REFERENCES promotion.coupon (id),
    CONSTRAINT ck_coupon_redemption_amount CHECK (discount_amount >= 0),
    CONSTRAINT ck_coupon_redemption_status CHECK (status IN ('RESERVED','REDEEMED','RELEASED','REVERSED'))
);
CREATE UNIQUE INDEX uq_coupon_redemption_order ON promotion.coupon_redemption (coupon_id, order_id) WHERE NOT is_deleted;
CREATE INDEX ix_coupon_redemption_member_usage ON promotion.coupon_redemption (coupon_id, member_id) WHERE NOT is_deleted;
CREATE INDEX ix_coupon_redemption_order_id ON promotion.coupon_redemption (order_id) WHERE NOT is_deleted;
CREATE INDEX ix_coupon_redemption_stale_reserved ON promotion.coupon_redemption (reserved_at)
    WHERE status = 'RESERVED' AND NOT is_deleted;

-- balance_points / held_points = controlled denormalisation of points_transaction
-- (row locked via optimistic version; ledger is the source of truth).
CREATE TABLE promotion.gift_points_account (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    member_id       uuid NOT NULL,                      -- logical ref -> identity.member
    balance_points  int  NOT NULL DEFAULT 0,
    held_points     int  NOT NULL DEFAULT 0,
    CONSTRAINT pk_gift_points_account PRIMARY KEY (id),
    CONSTRAINT ck_gift_points_account_balance CHECK (balance_points >= 0 AND held_points >= 0)
);
CREATE UNIQUE INDEX uq_gift_points_account_member ON promotion.gift_points_account (member_id) WHERE NOT is_deleted;

CREATE TABLE promotion.points_transaction (
    LIKE platform.audit_base_append INCLUDING DEFAULTS,
    gift_points_account_id  uuid        NOT NULL,
    tx_type                 varchar(10) NOT NULL,
    points                  int         NOT NULL,
    order_id                uuid,                       -- logical ref -> ordering.customer_order
    expires_at              timestamptz,
    CONSTRAINT pk_points_transaction PRIMARY KEY (id),
    CONSTRAINT fk_points_transaction_account FOREIGN KEY (gift_points_account_id)
        REFERENCES promotion.gift_points_account (id),
    CONSTRAINT ck_points_transaction_type CHECK (tx_type IN ('EARN','RESERVE','RELEASE','REDEEM','EXPIRE','ADJUST')),
    CONSTRAINT ck_points_transaction_points CHECK (points <> 0)
);
CREATE INDEX ix_points_transaction_ledger ON promotion.points_transaction (gift_points_account_id, created_at DESC);
CREATE INDEX ix_points_transaction_order_id ON promotion.points_transaction (order_id) WHERE order_id IS NOT NULL;
CREATE INDEX ix_points_transaction_expiry ON promotion.points_transaction (expires_at)
    WHERE tx_type = 'EARN' AND expires_at IS NOT NULL;

-- =====================================================================
-- Triggers (audit / version / append-only)
-- =====================================================================
CALL platform.attach_audit_triggers('promotion');

COMMIT;
