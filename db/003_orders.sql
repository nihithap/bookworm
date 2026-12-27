-- =====================================================================
-- 003_orders.sql
-- Cart + ordering contexts
--   * schema cart     : cart, cart_item
--   * schema ordering : checkout, order, order lines, discounts, address
--                       snapshots, status history, returns
-- Depends on: 001_users.sql
-- Cross-context references (member, store, edition, coupon, ...) are logical
-- (indexed uuid columns, no FK) by design.
-- =====================================================================

BEGIN;

-- =====================================================================
-- SCHEMA cart
-- =====================================================================
CREATE TABLE cart.cart (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    member_id            uuid,                          -- logical ref -> identity.member
    guest_session_id     uuid,                          -- logical ref -> identity.guest_session
    store_id             uuid        NOT NULL,          -- logical ref -> store.store
    currency_id          uuid        NOT NULL,
    status               varchar(20) NOT NULL DEFAULT 'ACTIVE',
    merged_into_cart_id  uuid,
    last_activity_at     timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_cart PRIMARY KEY (id),
    CONSTRAINT fk_cart_currency FOREIGN KEY (currency_id) REFERENCES ref.currency (id),
    CONSTRAINT fk_cart_merged_into FOREIGN KEY (merged_into_cart_id) REFERENCES cart.cart (id),
    CONSTRAINT ck_cart_owner CHECK (num_nonnulls(member_id, guest_session_id) = 1),
    CONSTRAINT ck_cart_status CHECK (status IN ('ACTIVE','CHECKING_OUT','CONVERTED','MERGED','ABANDONED')),
    CONSTRAINT ck_cart_merge CHECK ((status = 'MERGED') = (merged_into_cart_id IS NOT NULL))
);
CREATE UNIQUE INDEX uq_cart_active_member ON cart.cart (member_id, store_id)
    WHERE member_id IS NOT NULL AND status = 'ACTIVE' AND NOT is_deleted;
CREATE UNIQUE INDEX uq_cart_active_guest ON cart.cart (guest_session_id, store_id)
    WHERE guest_session_id IS NOT NULL AND status = 'ACTIVE' AND NOT is_deleted;
CREATE INDEX ix_cart_member_id ON cart.cart (member_id) WHERE member_id IS NOT NULL AND NOT is_deleted;
CREATE INDEX ix_cart_guest_session_id ON cart.cart (guest_session_id) WHERE guest_session_id IS NOT NULL AND NOT is_deleted;
CREATE INDEX ix_cart_store_id ON cart.cart (store_id) WHERE NOT is_deleted;
CREATE INDEX ix_cart_currency_id ON cart.cart (currency_id) WHERE NOT is_deleted;
CREATE INDEX ix_cart_merged_into_cart_id ON cart.cart (merged_into_cart_id) WHERE merged_into_cart_id IS NOT NULL AND NOT is_deleted;
CREATE INDEX ix_cart_abandonment ON cart.cart (last_activity_at) WHERE status = 'ACTIVE' AND NOT is_deleted;

CREATE TABLE cart.cart_item (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    cart_id            uuid          NOT NULL,
    edition_id         uuid          NOT NULL,          -- logical ref -> catalog.edition
    quantity           int           NOT NULL,
    unit_price_amount  numeric(12,2) NOT NULL,          -- price snapshot at add time
    CONSTRAINT pk_cart_item PRIMARY KEY (id),
    CONSTRAINT fk_cart_item_cart FOREIGN KEY (cart_id) REFERENCES cart.cart (id),
    CONSTRAINT ck_cart_item_quantity CHECK (quantity > 0),
    CONSTRAINT ck_cart_item_price CHECK (unit_price_amount >= 0)
);
CREATE UNIQUE INDEX uq_cart_item ON cart.cart_item (cart_id, edition_id) WHERE NOT is_deleted;
CREATE INDEX ix_cart_item_edition_id ON cart.cart_item (edition_id) WHERE NOT is_deleted;

-- =====================================================================
-- SCHEMA ordering
-- =====================================================================
CREATE TABLE ordering.checkout_session (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    cart_id                uuid          NOT NULL,      -- logical ref -> cart.cart
    member_id              uuid          NOT NULL,      -- logical ref -> identity.member
    store_id               uuid          NOT NULL,      -- logical ref -> store.store
    currency_id            uuid          NOT NULL,
    status                 varchar(25)   NOT NULL DEFAULT 'STARTED',
    shipping_address_id    uuid,                        -- logical ref -> identity.address
    shipping_method_id     uuid,                        -- logical ref -> fulfilment.shipping_method
    shipping_amount        numeric(12,2),
    coupon_id              uuid,                        -- logical ref -> promotion.coupon
    gift_points_to_redeem  int           NOT NULL DEFAULT 0,
    expires_at             timestamptz   NOT NULL,
    CONSTRAINT pk_checkout_session PRIMARY KEY (id),
    CONSTRAINT fk_checkout_session_currency FOREIGN KEY (currency_id) REFERENCES ref.currency (id),
    CONSTRAINT ck_checkout_session_status CHECK (status IN
        ('STARTED','ADDRESS_SET','SHIPPING_SELECTED','READY_TO_PLACE','PLACED','EXPIRED')),
    CONSTRAINT ck_checkout_session_points CHECK (gift_points_to_redeem >= 0),
    CONSTRAINT ck_checkout_session_shipping CHECK (shipping_amount IS NULL OR shipping_amount >= 0)
);
CREATE UNIQUE INDEX uq_checkout_session_open_cart ON ordering.checkout_session (cart_id)
    WHERE status NOT IN ('PLACED','EXPIRED') AND NOT is_deleted;
CREATE INDEX ix_checkout_session_member_id ON ordering.checkout_session (member_id) WHERE NOT is_deleted;
CREATE INDEX ix_checkout_session_store_id ON ordering.checkout_session (store_id) WHERE NOT is_deleted;
CREATE INDEX ix_checkout_session_currency_id ON ordering.checkout_session (currency_id) WHERE NOT is_deleted;
CREATE INDEX ix_checkout_session_coupon_id ON ordering.checkout_session (coupon_id) WHERE coupon_id IS NOT NULL AND NOT is_deleted;
CREATE INDEX ix_checkout_session_expiry ON ordering.checkout_session (expires_at)
    WHERE status NOT IN ('PLACED','EXPIRED') AND NOT is_deleted;

CREATE TABLE ordering.checkout_line (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    checkout_session_id  uuid          NOT NULL,
    edition_id           uuid          NOT NULL,        -- logical ref -> catalog.edition
    quantity             int           NOT NULL,
    unit_price_amount    numeric(12,2) NOT NULL,
    CONSTRAINT pk_checkout_line PRIMARY KEY (id),
    CONSTRAINT fk_checkout_line_session FOREIGN KEY (checkout_session_id) REFERENCES ordering.checkout_session (id),
    CONSTRAINT ck_checkout_line_quantity CHECK (quantity > 0),
    CONSTRAINT ck_checkout_line_price CHECK (unit_price_amount >= 0)
);
CREATE UNIQUE INDEX uq_checkout_line ON ordering.checkout_line (checkout_session_id, edition_id) WHERE NOT is_deleted;
CREATE INDEX ix_checkout_line_edition_id ON ordering.checkout_line (edition_id) WHERE NOT is_deleted;

-- "order" is a reserved word, hence customer_order.
-- The order grand total is derived: see view ordering.v_order_total below.
CREATE TABLE ordering.customer_order (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    order_number         varchar(30)   NOT NULL,
    member_id            uuid          NOT NULL,        -- logical ref -> identity.member
    store_id             uuid          NOT NULL,        -- logical ref -> store.store
    checkout_session_id  uuid          NOT NULL,
    currency_id          uuid          NOT NULL,
    status               varchar(20)   NOT NULL DEFAULT 'CREATED',
    shipping_method_id   uuid,                          -- logical ref -> fulfilment.shipping_method
    shipping_amount      numeric(12,2) NOT NULL DEFAULT 0,
    cancel_reason        varchar(300),
    CONSTRAINT pk_customer_order PRIMARY KEY (id),
    CONSTRAINT fk_customer_order_checkout FOREIGN KEY (checkout_session_id) REFERENCES ordering.checkout_session (id),
    CONSTRAINT fk_customer_order_currency FOREIGN KEY (currency_id) REFERENCES ref.currency (id),
    CONSTRAINT ck_customer_order_status CHECK (status IN
        ('CREATED','PAYMENT_PENDING','PAYMENT_FAILED','CONFIRMED','SHIPPED','DELIVERED','COMPLETED',
         'CANCELLED','RETURN_REQUESTED','RETURNED','REFUNDED')),
    CONSTRAINT ck_customer_order_shipping CHECK (shipping_amount >= 0)
);
CREATE UNIQUE INDEX uq_customer_order_number ON ordering.customer_order (order_number) WHERE NOT is_deleted;
CREATE UNIQUE INDEX uq_customer_order_checkout ON ordering.customer_order (checkout_session_id) WHERE NOT is_deleted;
CREATE INDEX ix_customer_order_member ON ordering.customer_order (member_id, created_at DESC) WHERE NOT is_deleted;
CREATE INDEX ix_customer_order_status ON ordering.customer_order (status, created_at) WHERE NOT is_deleted;
CREATE INDEX ix_customer_order_store ON ordering.customer_order (store_id, created_at) WHERE NOT is_deleted;
CREATE INDEX ix_customer_order_currency_id ON ordering.customer_order (currency_id) WHERE NOT is_deleted;
CREATE INDEX ix_customer_order_shipping_method_id ON ordering.customer_order (shipping_method_id)
    WHERE shipping_method_id IS NOT NULL AND NOT is_deleted;

CREATE TABLE ordering.order_line (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    order_id          uuid          NOT NULL,
    line_number       smallint      NOT NULL,
    edition_id        uuid          NOT NULL,           -- logical ref -> catalog.edition
    book_id           uuid          NOT NULL,           -- logical ref -> catalog.book
    title_snapshot    varchar(300)  NOT NULL,
    isbn13_snapshot   char(13)      NOT NULL,
    fulfilment_type   varchar(10)   NOT NULL,
    quantity          int           NOT NULL,
    unit_price_amount numeric(12,2) NOT NULL,
    tax_amount        numeric(12,2) NOT NULL DEFAULT 0,
    CONSTRAINT pk_order_line PRIMARY KEY (id),
    CONSTRAINT fk_order_line_order FOREIGN KEY (order_id) REFERENCES ordering.customer_order (id),
    CONSTRAINT ck_order_line_fulfilment CHECK (fulfilment_type IN ('PHYSICAL','DIGITAL')),
    CONSTRAINT ck_order_line_values CHECK (quantity > 0 AND unit_price_amount >= 0 AND tax_amount >= 0 AND line_number > 0)
);
CREATE UNIQUE INDEX uq_order_line_number ON ordering.order_line (order_id, line_number) WHERE NOT is_deleted;
CREATE INDEX ix_order_line_edition_id ON ordering.order_line (edition_id) WHERE NOT is_deleted;
CREATE INDEX ix_order_line_book_id ON ordering.order_line (book_id) WHERE NOT is_deleted;

CREATE TABLE ordering.order_discount (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    order_id               uuid          NOT NULL,
    discount_type          varchar(12)   NOT NULL,
    coupon_redemption_id   uuid,                        -- logical ref -> promotion.coupon_redemption
    points_redeemed        int,
    amount                 numeric(12,2) NOT NULL,
    CONSTRAINT pk_order_discount PRIMARY KEY (id),
    CONSTRAINT fk_order_discount_order FOREIGN KEY (order_id) REFERENCES ordering.customer_order (id),
    CONSTRAINT ck_order_discount_type CHECK (discount_type IN ('COUPON','GIFT_POINTS')),
    CONSTRAINT ck_order_discount_amount CHECK (amount > 0),
    CONSTRAINT ck_order_discount_source CHECK (
        (discount_type = 'COUPON' AND coupon_redemption_id IS NOT NULL AND points_redeemed IS NULL)
        OR (discount_type = 'GIFT_POINTS' AND points_redeemed > 0 AND coupon_redemption_id IS NULL))
);
CREATE UNIQUE INDEX uq_order_discount_type ON ordering.order_discount (order_id, discount_type) WHERE NOT is_deleted;
CREATE INDEX ix_order_discount_redemption_id ON ordering.order_discount (coupon_redemption_id)
    WHERE coupon_redemption_id IS NOT NULL AND NOT is_deleted;

-- Immutable snapshot of the addresses used for this order
CREATE TABLE ordering.order_address (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    order_id        uuid         NOT NULL,
    address_type    varchar(10)  NOT NULL,
    recipient_name  varchar(120) NOT NULL,
    phone           varchar(20)  NOT NULL,
    line1           varchar(200) NOT NULL,
    line2           varchar(200),
    city            varchar(100) NOT NULL,
    state_name      varchar(100) NOT NULL,
    pincode         varchar(10)  NOT NULL,
    country_iso2    char(2)      NOT NULL,
    CONSTRAINT pk_order_address PRIMARY KEY (id),
    CONSTRAINT fk_order_address_order FOREIGN KEY (order_id) REFERENCES ordering.customer_order (id),
    CONSTRAINT ck_order_address_type CHECK (address_type IN ('SHIPPING','BILLING'))
);
CREATE UNIQUE INDEX uq_order_address_type ON ordering.order_address (order_id, address_type) WHERE NOT is_deleted;

CREATE TABLE ordering.order_status_history (
    LIKE platform.audit_base_append INCLUDING DEFAULTS,
    order_id     uuid         NOT NULL,
    from_status  varchar(20),
    to_status    varchar(20)  NOT NULL,
    reason       varchar(300),
    CONSTRAINT pk_order_status_history PRIMARY KEY (id),
    CONSTRAINT fk_order_status_history_order FOREIGN KEY (order_id) REFERENCES ordering.customer_order (id)
);
CREATE INDEX ix_order_status_history_order ON ordering.order_status_history (order_id, created_at);

CREATE TABLE ordering.return_reason (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    code         varchar(40)  NOT NULL,
    description  varchar(200) NOT NULL,
    CONSTRAINT pk_return_reason PRIMARY KEY (id)
);
CREATE UNIQUE INDEX uq_return_reason_code ON ordering.return_reason (code) WHERE NOT is_deleted;

CREATE TABLE ordering.return_request (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    order_id        uuid          NOT NULL,
    request_number  varchar(30)   NOT NULL,
    reason_id       uuid          NOT NULL,
    comment         varchar(1000),
    status          varchar(20)   NOT NULL DEFAULT 'REQUESTED',
    CONSTRAINT pk_return_request PRIMARY KEY (id),
    CONSTRAINT fk_return_request_order FOREIGN KEY (order_id) REFERENCES ordering.customer_order (id),
    CONSTRAINT fk_return_request_reason FOREIGN KEY (reason_id) REFERENCES ordering.return_reason (id),
    CONSTRAINT ck_return_request_status CHECK (status IN
        ('REQUESTED','APPROVED','REJECTED','PICKUP_SCHEDULED','IN_TRANSIT','RECEIVED','COMPLETED'))
);
CREATE UNIQUE INDEX uq_return_request_number ON ordering.return_request (request_number) WHERE NOT is_deleted;
CREATE INDEX ix_return_request_order_id ON ordering.return_request (order_id) WHERE NOT is_deleted;
CREATE INDEX ix_return_request_reason_id ON ordering.return_request (reason_id) WHERE NOT is_deleted;
CREATE INDEX ix_return_request_status ON ordering.return_request (status, created_at) WHERE NOT is_deleted;

CREATE TABLE ordering.return_line (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    return_request_id  uuid NOT NULL,
    order_line_id      uuid NOT NULL,
    quantity           int  NOT NULL,
    CONSTRAINT pk_return_line PRIMARY KEY (id),
    CONSTRAINT fk_return_line_request FOREIGN KEY (return_request_id) REFERENCES ordering.return_request (id),
    CONSTRAINT fk_return_line_order_line FOREIGN KEY (order_line_id) REFERENCES ordering.order_line (id),
    CONSTRAINT ck_return_line_quantity CHECK (quantity > 0)
);
CREATE UNIQUE INDEX uq_return_line ON ordering.return_line (return_request_id, order_line_id) WHERE NOT is_deleted;
CREATE INDEX ix_return_line_order_line_id ON ordering.return_line (order_line_id) WHERE NOT is_deleted;

CREATE TABLE ordering.return_status_history (
    LIKE platform.audit_base_append INCLUDING DEFAULTS,
    return_request_id  uuid         NOT NULL,
    from_status        varchar(20),
    to_status          varchar(20)  NOT NULL,
    reason             varchar(300),
    CONSTRAINT pk_return_status_history PRIMARY KEY (id),
    CONSTRAINT fk_return_status_history_request FOREIGN KEY (return_request_id) REFERENCES ordering.return_request (id)
);
CREATE INDEX ix_return_status_history_request ON ordering.return_status_history (return_request_id, created_at);

-- ---------------------------------------------------------------------
-- Derived order totals (not stored, keeps the model in 3NF)
--   grand_total = SUM(qty * unit_price + tax) + shipping_amount - SUM(discounts)
-- ---------------------------------------------------------------------
CREATE OR REPLACE VIEW ordering.v_order_total AS
SELECT o.id AS order_id,
       o.order_number,
       o.currency_id,
       COALESCE(l.subtotal, 0)      AS subtotal_amount,
       COALESCE(l.tax_total, 0)     AS tax_amount,
       o.shipping_amount,
       COALESCE(d.discount_total, 0) AS discount_amount,
       COALESCE(l.subtotal, 0) + COALESCE(l.tax_total, 0) + o.shipping_amount
         - COALESCE(d.discount_total, 0) AS grand_total_amount
  FROM ordering.customer_order o
  LEFT JOIN (SELECT order_id,
                    SUM(quantity * unit_price_amount) AS subtotal,
                    SUM(tax_amount)                   AS tax_total
               FROM ordering.order_line
              WHERE NOT is_deleted
              GROUP BY order_id) l ON l.order_id = o.id
  LEFT JOIN (SELECT order_id, SUM(amount) AS discount_total
               FROM ordering.order_discount
              WHERE NOT is_deleted
              GROUP BY order_id) d ON d.order_id = o.id
 WHERE NOT o.is_deleted;

-- =====================================================================
-- Seed data
-- =====================================================================
INSERT INTO ordering.return_reason (code, description) VALUES
    ('DAMAGED',          'Item arrived damaged'),
    ('WRONG_ITEM',       'Wrong item delivered'),
    ('NOT_AS_DESCRIBED', 'Item not as described'),
    ('OTHER',            'Other')
ON CONFLICT (code) WHERE NOT is_deleted DO NOTHING;

-- =====================================================================
-- Triggers (audit / version / append-only)
-- =====================================================================
CALL platform.attach_audit_triggers('cart');
CALL platform.attach_audit_triggers('ordering');

COMMIT;
