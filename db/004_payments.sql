-- =====================================================================
-- 004_payments.sql
-- Payment context
--   * gateways, payments, payment attempts, gateway webhook events
--   * refunds
--   * wallet + wallet ledger
-- Depends on: 001_users.sql
-- order_id / member_id / return_request_id are logical references
-- (no FK) to the ordering and identity contexts.
-- =====================================================================

BEGIN;

CREATE TABLE payment.gateway (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    code    varchar(30)  NOT NULL,
    name    varchar(100) NOT NULL,
    status  varchar(15)  NOT NULL DEFAULT 'ACTIVE',
    CONSTRAINT pk_gateway PRIMARY KEY (id),
    CONSTRAINT ck_gateway_status CHECK (status IN ('ACTIVE','INACTIVE'))
);
CREATE UNIQUE INDEX uq_gateway_code ON payment.gateway (code) WHERE NOT is_deleted;

-- One payment = one amount collected with one method for one order
-- (an order can have several, e.g. wallet + card). Captured/refunded totals are derived.
CREATE TABLE payment.payment (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    order_id         uuid          NOT NULL,            -- logical ref -> ordering.customer_order
    member_id        uuid          NOT NULL,            -- logical ref -> identity.member
    currency_id      uuid          NOT NULL,
    amount           numeric(12,2) NOT NULL,
    payment_method   varchar(15)   NOT NULL,
    status           varchar(25)   NOT NULL DEFAULT 'INITIATED',
    idempotency_key  varchar(64)   NOT NULL,
    captured_at      timestamptz,
    CONSTRAINT pk_payment PRIMARY KEY (id),
    CONSTRAINT fk_payment_currency FOREIGN KEY (currency_id) REFERENCES ref.currency (id),
    CONSTRAINT ck_payment_amount CHECK (amount > 0),
    CONSTRAINT ck_payment_method CHECK (payment_method IN ('CARD','UPI','NET_BANKING','WALLET','COD')),
    CONSTRAINT ck_payment_status CHECK (status IN
        ('INITIATED','AUTHORISED','CAPTURED','PARTIALLY_REFUNDED','REFUNDED','FAILED','CANCELLED'))
);
CREATE UNIQUE INDEX uq_payment_idempotency_key ON payment.payment (idempotency_key) WHERE NOT is_deleted;
CREATE INDEX ix_payment_order_id ON payment.payment (order_id) WHERE NOT is_deleted;
CREATE INDEX ix_payment_member_history ON payment.payment (member_id, created_at DESC) WHERE NOT is_deleted;
CREATE INDEX ix_payment_currency_id ON payment.payment (currency_id) WHERE NOT is_deleted;
CREATE INDEX ix_payment_reconcile ON payment.payment (status, created_at)
    WHERE status IN ('INITIATED','AUTHORISED') AND NOT is_deleted;

CREATE TABLE payment.payment_attempt (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    payment_id           uuid          NOT NULL,
    gateway_id           uuid,                          -- NULL for WALLET / COD
    attempt_number       smallint      NOT NULL,
    gateway_order_ref    varchar(100),
    gateway_payment_ref  varchar(100),
    status               varchar(15)   NOT NULL DEFAULT 'INITIATED',
    failure_code         varchar(50),
    failure_message      varchar(300),
    completed_at         timestamptz,
    CONSTRAINT pk_payment_attempt PRIMARY KEY (id),
    CONSTRAINT fk_payment_attempt_payment FOREIGN KEY (payment_id) REFERENCES payment.payment (id),
    CONSTRAINT fk_payment_attempt_gateway FOREIGN KEY (gateway_id) REFERENCES payment.gateway (id),
    CONSTRAINT ck_payment_attempt_number CHECK (attempt_number > 0),
    CONSTRAINT ck_payment_attempt_status CHECK (status IN
        ('INITIATED','AUTHORISED','CAPTURED','FAILED','CANCELLED'))
);
CREATE UNIQUE INDEX uq_payment_attempt_number ON payment.payment_attempt (payment_id, attempt_number) WHERE NOT is_deleted;
CREATE UNIQUE INDEX uq_payment_attempt_gateway_ref ON payment.payment_attempt (gateway_id, gateway_payment_ref)
    WHERE gateway_payment_ref IS NOT NULL AND NOT is_deleted;
CREATE INDEX ix_payment_attempt_gateway_id ON payment.payment_attempt (gateway_id)
    WHERE gateway_id IS NOT NULL AND NOT is_deleted;

-- Raw gateway webhooks; external_event_id de-duplicates redeliveries
CREATE TABLE payment.gateway_event (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    gateway_id          uuid         NOT NULL,
    payment_attempt_id  uuid,
    external_event_id   varchar(100) NOT NULL,
    event_type          varchar(60)  NOT NULL,
    payload             jsonb        NOT NULL,
    signature_valid     boolean      NOT NULL,
    processing_status   varchar(12)  NOT NULL DEFAULT 'RECEIVED',
    received_at         timestamptz  NOT NULL DEFAULT now(),
    processed_at        timestamptz,
    CONSTRAINT pk_gateway_event PRIMARY KEY (id),
    CONSTRAINT fk_gateway_event_gateway FOREIGN KEY (gateway_id) REFERENCES payment.gateway (id),
    CONSTRAINT fk_gateway_event_attempt FOREIGN KEY (payment_attempt_id) REFERENCES payment.payment_attempt (id),
    CONSTRAINT ck_gateway_event_status CHECK (processing_status IN ('RECEIVED','PROCESSED','IGNORED','FAILED'))
);
CREATE UNIQUE INDEX uq_gateway_event_external ON payment.gateway_event (gateway_id, external_event_id) WHERE NOT is_deleted;
CREATE INDEX ix_gateway_event_attempt_id ON payment.gateway_event (payment_attempt_id)
    WHERE payment_attempt_id IS NOT NULL AND NOT is_deleted;
CREATE INDEX ix_gateway_event_queue ON payment.gateway_event (received_at)
    WHERE processing_status IN ('RECEIVED','FAILED') AND NOT is_deleted;

CREATE TABLE payment.refund (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    payment_id          uuid          NOT NULL,
    refund_number       varchar(30)   NOT NULL,
    return_request_id   uuid,                           -- logical ref -> ordering.return_request
    amount              numeric(12,2) NOT NULL,         -- SUM(refunds) <= captured amount (service rule)
    reason              varchar(20)   NOT NULL,
    status              varchar(12)   NOT NULL DEFAULT 'REQUESTED',
    gateway_refund_ref  varchar(100),
    idempotency_key     varchar(64)   NOT NULL,
    completed_at        timestamptz,
    CONSTRAINT pk_refund PRIMARY KEY (id),
    CONSTRAINT fk_refund_payment FOREIGN KEY (payment_id) REFERENCES payment.payment (id),
    CONSTRAINT ck_refund_amount CHECK (amount > 0),
    CONSTRAINT ck_refund_reason CHECK (reason IN ('ORDER_CANCELLED','RETURN','GATEWAY_ERROR','GOODWILL')),
    CONSTRAINT ck_refund_status CHECK (status IN ('REQUESTED','PROCESSING','COMPLETED','FAILED'))
);
CREATE UNIQUE INDEX uq_refund_number ON payment.refund (refund_number) WHERE NOT is_deleted;
CREATE UNIQUE INDEX uq_refund_idempotency_key ON payment.refund (idempotency_key) WHERE NOT is_deleted;
CREATE INDEX ix_refund_payment_status ON payment.refund (payment_id, status) WHERE NOT is_deleted;
CREATE INDEX ix_refund_return_request_id ON payment.refund (return_request_id)
    WHERE return_request_id IS NOT NULL AND NOT is_deleted;

-- Wallet balance columns are the one controlled denormalisation (row that is
-- locked/checked under optimistic locking); wallet_transaction is the source of truth.
CREATE TABLE payment.wallet (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    member_id       uuid          NOT NULL,             -- logical ref -> identity.member
    currency_id     uuid          NOT NULL,
    balance_amount  numeric(12,2) NOT NULL DEFAULT 0,
    held_amount     numeric(12,2) NOT NULL DEFAULT 0,
    status          varchar(10)   NOT NULL DEFAULT 'ACTIVE',
    CONSTRAINT pk_wallet PRIMARY KEY (id),
    CONSTRAINT fk_wallet_currency FOREIGN KEY (currency_id) REFERENCES ref.currency (id),
    CONSTRAINT ck_wallet_balance CHECK (balance_amount >= 0 AND held_amount >= 0),
    CONSTRAINT ck_wallet_status CHECK (status IN ('ACTIVE','FROZEN'))
);
CREATE UNIQUE INDEX uq_wallet_member_currency ON payment.wallet (member_id, currency_id) WHERE NOT is_deleted;
CREATE INDEX ix_wallet_currency_id ON payment.wallet (currency_id) WHERE NOT is_deleted;

CREATE TABLE payment.wallet_transaction (
    LIKE platform.audit_base_append INCLUDING DEFAULTS,
    wallet_id       uuid          NOT NULL,
    tx_type         varchar(10)   NOT NULL,
    amount          numeric(12,2) NOT NULL,
    reference_type  varchar(15)   NOT NULL,
    reference_id    uuid,
    CONSTRAINT pk_wallet_transaction PRIMARY KEY (id),
    CONSTRAINT fk_wallet_transaction_wallet FOREIGN KEY (wallet_id) REFERENCES payment.wallet (id),
    CONSTRAINT ck_wallet_transaction_type CHECK (tx_type IN ('CREDIT','DEBIT','HOLD','RELEASE')),
    CONSTRAINT ck_wallet_transaction_amount CHECK (amount > 0),
    CONSTRAINT ck_wallet_transaction_reference CHECK (reference_type IN ('ORDER','REFUND','TOPUP','ADJUSTMENT'))
);
CREATE UNIQUE INDEX uq_wallet_transaction_idempotency ON payment.wallet_transaction
    (wallet_id, tx_type, reference_type, reference_id) WHERE reference_id IS NOT NULL;
CREATE INDEX ix_wallet_transaction_statement ON payment.wallet_transaction (wallet_id, created_at DESC);

-- =====================================================================
-- Triggers (audit / version / append-only)
-- =====================================================================
CALL platform.attach_audit_triggers('payment');

COMMIT;
