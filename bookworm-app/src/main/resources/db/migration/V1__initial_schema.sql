-- V1: initial schema. Generated from db/001_users.sql .. db/007_coupons.sql (the top-level BEGIN/COMMIT of each
-- file is removed: Flyway runs the whole migration in one transaction). Do not edit; add a new migration instead.


-- ===== 001_users.sql =====
-- =====================================================================
-- 001_users.sql
-- Foundation + user-facing contexts
--   * extensions, schemas, audit templates, trigger helpers
--   * schema ref          : shared reference data
--   * schema identity     : members, credentials, sessions, roles, addresses
--   * schema store        : stores, store policies, sales catalogs
--   * schema engagement   : wishlist, followed authors
--   * schema notification : templates, notifications
--   * schema platform     : audit log
--   * per-schema outbox_event / processed_message tables
-- Run this file FIRST. PostgreSQL 14+ is required.
--
-- Conventions
--   * PK: id uuid (gen_random_uuid()).
--   * Audit columns on every mutable table:
--       created_at, created_by, updated_at, updated_by, version, is_deleted
--   * Append-only tables (ledgers/history) carry only id, created_at, created_by.
--   * version is the optimistic-lock counter. The app updates with
--       UPDATE ... WHERE id = :id AND version = :v   (0 rows => conflict)
--     and the trigger platform.fn_audit_on_update() increments it.
--   * Soft delete = is_deleted = true. Business uniqueness is enforced by
--     partial unique indexes WHERE NOT is_deleted.
--   * Cross-context references are logical (indexed uuid, no FK).
-- =====================================================================


CREATE EXTENSION IF NOT EXISTS citext;
CREATE EXTENSION IF NOT EXISTS btree_gist;
CREATE EXTENSION IF NOT EXISTS pg_trgm;

CREATE SCHEMA IF NOT EXISTS platform;
CREATE SCHEMA IF NOT EXISTS ref;
CREATE SCHEMA IF NOT EXISTS identity;
CREATE SCHEMA IF NOT EXISTS store;
CREATE SCHEMA IF NOT EXISTS catalog;
CREATE SCHEMA IF NOT EXISTS review;
CREATE SCHEMA IF NOT EXISTS engagement;
CREATE SCHEMA IF NOT EXISTS recommendation;
CREATE SCHEMA IF NOT EXISTS cart;
CREATE SCHEMA IF NOT EXISTS ordering;
CREATE SCHEMA IF NOT EXISTS promotion;
CREATE SCHEMA IF NOT EXISTS payment;
CREATE SCHEMA IF NOT EXISTS fulfilment;
CREATE SCHEMA IF NOT EXISTS notification;

-- ---------------------------------------------------------------------
-- Audit templates (used with CREATE TABLE ... (LIKE platform.audit_base ...))
-- The all-zero-ending UUID ...0001 is the built-in "system" actor.
-- ---------------------------------------------------------------------
CREATE TABLE platform.audit_base (
    id          uuid        NOT NULL DEFAULT gen_random_uuid(),
    created_at  timestamptz NOT NULL DEFAULT now(),
    created_by  uuid        NOT NULL DEFAULT '00000000-0000-0000-0000-000000000001',
    updated_at  timestamptz NOT NULL DEFAULT now(),
    updated_by  uuid        NOT NULL DEFAULT '00000000-0000-0000-0000-000000000001',
    version     bigint      NOT NULL DEFAULT 0,
    is_deleted  boolean     NOT NULL DEFAULT false
);
COMMENT ON TABLE platform.audit_base IS
    'Template only (used via LIKE). Standard audit/soft-delete/optimistic-lock columns for mutable tables. Never holds rows.';

CREATE TABLE platform.audit_base_append (
    id          uuid        NOT NULL DEFAULT gen_random_uuid(),
    created_at  timestamptz NOT NULL DEFAULT now(),
    created_by  uuid        NOT NULL DEFAULT '00000000-0000-0000-0000-000000000001'
);
COMMENT ON TABLE platform.audit_base_append IS
    'Template only (used via LIKE). Columns for insert-only ledger/history tables. Never holds rows.';

-- ---------------------------------------------------------------------
-- Trigger functions
-- ---------------------------------------------------------------------
CREATE OR REPLACE FUNCTION platform.fn_audit_on_update()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    NEW.version    := OLD.version + 1;   -- optimistic-lock counter
    NEW.updated_at := now();
    NEW.created_at := OLD.created_at;    -- immutable
    NEW.created_by := OLD.created_by;    -- immutable
    NEW.id         := OLD.id;            -- immutable
    RETURN NEW;
END;
$$;

CREATE OR REPLACE FUNCTION platform.fn_block_update()
RETURNS trigger
LANGUAGE plpgsql
AS $$
BEGIN
    RAISE EXCEPTION 'Table %.% is append-only; UPDATE is not allowed', TG_TABLE_SCHEMA, TG_TABLE_NAME;
END;
$$;

-- Attaches the right trigger to every table of a schema:
--   tables with a "version" column        -> BEFORE UPDATE audit/version trigger
--   tables with created_by but no updated_by -> BEFORE UPDATE block (append-only)
CREATE OR REPLACE PROCEDURE platform.attach_audit_triggers(p_schema text)
LANGUAGE plpgsql
AS $$
DECLARE
    r record;
BEGIN
    FOR r IN
        SELECT c.table_name,
               bool_or(c.column_name = 'version')    AS has_version,
               bool_or(c.column_name = 'created_by') AS has_created_by,
               bool_or(c.column_name = 'updated_by') AS has_updated_by
          FROM information_schema.columns c
          JOIN information_schema.tables  t
            ON t.table_schema = c.table_schema
           AND t.table_name   = c.table_name
           AND t.table_type   = 'BASE TABLE'
         WHERE c.table_schema = p_schema
         GROUP BY c.table_name
    LOOP
        EXECUTE format('DROP TRIGGER IF EXISTS trg_audit_update ON %I.%I', p_schema, r.table_name);
        EXECUTE format('DROP TRIGGER IF EXISTS trg_append_only  ON %I.%I', p_schema, r.table_name);
        IF r.has_version THEN
            EXECUTE format(
                'CREATE TRIGGER trg_audit_update BEFORE UPDATE ON %I.%I '
                'FOR EACH ROW EXECUTE FUNCTION platform.fn_audit_on_update()',
                p_schema, r.table_name);
        ELSIF r.has_created_by AND NOT r.has_updated_by THEN
            EXECUTE format(
                'CREATE TRIGGER trg_append_only BEFORE UPDATE ON %I.%I '
                'FOR EACH ROW EXECUTE FUNCTION platform.fn_block_update()',
                p_schema, r.table_name);
        END IF;
    END LOOP;
END;
$$;

-- Creates the transactional outbox + inbox tables inside a context schema.
CREATE OR REPLACE PROCEDURE platform.create_messaging_tables(p_schema text)
LANGUAGE plpgsql
AS $$
BEGIN
    EXECUTE format($f$
        CREATE TABLE IF NOT EXISTS %1$I.outbox_event (
            id               uuid        NOT NULL DEFAULT gen_random_uuid(),
            aggregate_type   varchar(50) NOT NULL,
            aggregate_id     uuid        NOT NULL,
            event_type       varchar(80) NOT NULL,
            payload          jsonb       NOT NULL,
            occurred_at      timestamptz NOT NULL DEFAULT now(),
            created_at       timestamptz NOT NULL DEFAULT now(),
            published_at     timestamptz,
            publish_attempts smallint    NOT NULL DEFAULT 0,
            CONSTRAINT pk_outbox_event PRIMARY KEY (id)
        )$f$, p_schema);
    EXECUTE format($f$
        CREATE INDEX IF NOT EXISTS ix_outbox_event_unpublished
            ON %1$I.outbox_event (created_at) WHERE published_at IS NULL$f$, p_schema);
    EXECUTE format($f$
        CREATE TABLE IF NOT EXISTS %1$I.processed_message (
            id            uuid         NOT NULL DEFAULT gen_random_uuid(),
            message_id    uuid         NOT NULL,
            consumer_name varchar(80)  NOT NULL,
            processed_at  timestamptz  NOT NULL DEFAULT now(),
            CONSTRAINT pk_processed_message PRIMARY KEY (id),
            CONSTRAINT uq_processed_message UNIQUE (message_id, consumer_name)
        )$f$, p_schema);
END;
$$;

-- =====================================================================
-- SCHEMA ref : shared reference data
-- =====================================================================
CREATE TABLE ref.currency (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    code        char(3)      NOT NULL,
    name        varchar(60)  NOT NULL,
    minor_unit  smallint     NOT NULL DEFAULT 2,
    CONSTRAINT pk_currency PRIMARY KEY (id),
    CONSTRAINT ck_currency_minor_unit CHECK (minor_unit BETWEEN 0 AND 4)
);
CREATE UNIQUE INDEX uq_currency_code ON ref.currency (code) WHERE NOT is_deleted;

CREATE TABLE ref.country (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    iso2        char(2)      NOT NULL,
    name        varchar(100) NOT NULL,
    CONSTRAINT pk_country PRIMARY KEY (id)
);
CREATE UNIQUE INDEX uq_country_iso2 ON ref.country (iso2) WHERE NOT is_deleted;

CREATE TABLE ref.state (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    country_id  uuid         NOT NULL,
    code        varchar(10)  NOT NULL,
    name        varchar(100) NOT NULL,
    CONSTRAINT pk_state PRIMARY KEY (id),
    CONSTRAINT fk_state_country FOREIGN KEY (country_id) REFERENCES ref.country (id)
);
CREATE UNIQUE INDEX uq_state_country_code ON ref.state (country_id, code) WHERE NOT is_deleted;
CREATE INDEX ix_state_country_id ON ref.state (country_id) WHERE NOT is_deleted;

CREATE TABLE ref.postal_area (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    state_id    uuid         NOT NULL,
    pincode     varchar(10)  NOT NULL,
    city        varchar(100) NOT NULL,
    CONSTRAINT pk_postal_area PRIMARY KEY (id),
    CONSTRAINT fk_postal_area_state FOREIGN KEY (state_id) REFERENCES ref.state (id)
);
CREATE UNIQUE INDEX uq_postal_area_state_pincode ON ref.postal_area (state_id, pincode) WHERE NOT is_deleted;
CREATE INDEX ix_postal_area_state_id ON ref.postal_area (state_id) WHERE NOT is_deleted;
CREATE INDEX ix_postal_area_pincode ON ref.postal_area (pincode) WHERE NOT is_deleted;

CREATE TABLE ref.language (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    iso_code    varchar(8)   NOT NULL,
    name        varchar(60)  NOT NULL,
    CONSTRAINT pk_language PRIMARY KEY (id)
);
CREATE UNIQUE INDEX uq_language_iso_code ON ref.language (iso_code) WHERE NOT is_deleted;

CREATE TABLE ref.book_format (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    code        varchar(20)  NOT NULL,
    name        varchar(60)  NOT NULL,
    is_digital  boolean      NOT NULL DEFAULT false,
    CONSTRAINT pk_book_format PRIMARY KEY (id)
);
CREATE UNIQUE INDEX uq_book_format_code ON ref.book_format (code) WHERE NOT is_deleted;

-- =====================================================================
-- SCHEMA identity
-- =====================================================================
CREATE TABLE identity.member (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    email                  citext       NOT NULL,
    phone                  varchar(20),
    first_name             varchar(80)  NOT NULL,
    last_name              varchar(80),
    status                 varchar(20)  NOT NULL DEFAULT 'REGISTERED',
    email_verified_at      timestamptz,
    last_login_at          timestamptz,
    preferred_language_id  uuid,
    CONSTRAINT pk_member PRIMARY KEY (id),
    CONSTRAINT fk_member_preferred_language FOREIGN KEY (preferred_language_id) REFERENCES ref.language (id),
    CONSTRAINT ck_member_status CHECK (status IN ('REGISTERED','ACTIVE','LOCKED','SUSPENDED','DEACTIVATED'))
);
CREATE UNIQUE INDEX uq_member_email ON identity.member (email) WHERE NOT is_deleted;
CREATE UNIQUE INDEX uq_member_phone ON identity.member (phone) WHERE phone IS NOT NULL AND NOT is_deleted;
CREATE INDEX ix_member_preferred_language_id ON identity.member (preferred_language_id) WHERE NOT is_deleted;
CREATE INDEX ix_member_status ON identity.member (status) WHERE NOT is_deleted;

CREATE TABLE identity.member_credential (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    member_id            uuid         NOT NULL,
    password_hash        varchar(255) NOT NULL,
    hash_algorithm       varchar(20)  NOT NULL,
    password_changed_at  timestamptz  NOT NULL DEFAULT now(),
    failed_attempts      smallint     NOT NULL DEFAULT 0,
    locked_until         timestamptz,
    CONSTRAINT pk_member_credential PRIMARY KEY (id),
    CONSTRAINT fk_member_credential_member FOREIGN KEY (member_id) REFERENCES identity.member (id),
    CONSTRAINT ck_member_credential_attempts CHECK (failed_attempts >= 0)
);
CREATE UNIQUE INDEX uq_member_credential_member ON identity.member_credential (member_id) WHERE NOT is_deleted;

CREATE TABLE identity.member_token (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    member_id    uuid         NOT NULL,
    token_type   varchar(20)  NOT NULL,
    token_hash   varchar(128) NOT NULL,
    expires_at   timestamptz  NOT NULL,
    used_at      timestamptz,
    CONSTRAINT pk_member_token PRIMARY KEY (id),
    CONSTRAINT fk_member_token_member FOREIGN KEY (member_id) REFERENCES identity.member (id),
    CONSTRAINT ck_member_token_type CHECK (token_type IN ('EMAIL_VERIFY','PASSWORD_RESET'))
);
CREATE UNIQUE INDEX uq_member_token_hash ON identity.member_token (token_hash) WHERE NOT is_deleted;
CREATE INDEX ix_member_token_member_open ON identity.member_token (member_id, token_type)
    WHERE used_at IS NULL AND NOT is_deleted;

CREATE TABLE identity.auth_session (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    member_id            uuid         NOT NULL,
    refresh_token_hash   varchar(128) NOT NULL,
    issued_at            timestamptz  NOT NULL DEFAULT now(),
    expires_at           timestamptz  NOT NULL,
    revoked_at           timestamptz,
    ip_address           inet,
    user_agent           varchar(255),
    CONSTRAINT pk_auth_session PRIMARY KEY (id),
    CONSTRAINT fk_auth_session_member FOREIGN KEY (member_id) REFERENCES identity.member (id),
    CONSTRAINT ck_auth_session_expiry CHECK (expires_at > issued_at)
);
CREATE UNIQUE INDEX uq_auth_session_refresh_token ON identity.auth_session (refresh_token_hash) WHERE NOT is_deleted;
CREATE INDEX ix_auth_session_member_active ON identity.auth_session (member_id, expires_at)
    WHERE revoked_at IS NULL AND NOT is_deleted;

CREATE TABLE identity.guest_session (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    token_hash            varchar(128) NOT NULL,
    status                varchar(20)  NOT NULL DEFAULT 'ACTIVE',
    expires_at            timestamptz  NOT NULL,
    converted_member_id   uuid,
    converted_at          timestamptz,
    ip_address            inet,
    user_agent            varchar(255),
    CONSTRAINT pk_guest_session PRIMARY KEY (id),
    CONSTRAINT fk_guest_session_member FOREIGN KEY (converted_member_id) REFERENCES identity.member (id),
    CONSTRAINT ck_guest_session_status CHECK (status IN ('ACTIVE','CONVERTED','EXPIRED'))
);
CREATE UNIQUE INDEX uq_guest_session_token ON identity.guest_session (token_hash) WHERE NOT is_deleted;
CREATE INDEX ix_guest_session_converted_member_id ON identity.guest_session (converted_member_id) WHERE NOT is_deleted;
CREATE INDEX ix_guest_session_active_expiry ON identity.guest_session (expires_at)
    WHERE status = 'ACTIVE' AND NOT is_deleted;

CREATE TABLE identity.role (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    code         varchar(40)  NOT NULL,
    name         varchar(80)  NOT NULL,
    description  varchar(255),
    CONSTRAINT pk_role PRIMARY KEY (id)
);
CREATE UNIQUE INDEX uq_role_code ON identity.role (code) WHERE NOT is_deleted;

CREATE TABLE identity.entitlement (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    code         varchar(60)  NOT NULL,
    name         varchar(80)  NOT NULL,
    description  varchar(255),
    CONSTRAINT pk_entitlement PRIMARY KEY (id)
);
CREATE UNIQUE INDEX uq_entitlement_code ON identity.entitlement (code) WHERE NOT is_deleted;

CREATE TABLE identity.role_entitlement (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    role_id         uuid NOT NULL,
    entitlement_id  uuid NOT NULL,
    CONSTRAINT pk_role_entitlement PRIMARY KEY (id),
    CONSTRAINT fk_role_entitlement_role FOREIGN KEY (role_id) REFERENCES identity.role (id),
    CONSTRAINT fk_role_entitlement_entitlement FOREIGN KEY (entitlement_id) REFERENCES identity.entitlement (id)
);
CREATE UNIQUE INDEX uq_role_entitlement ON identity.role_entitlement (role_id, entitlement_id) WHERE NOT is_deleted;
CREATE INDEX ix_role_entitlement_entitlement_id ON identity.role_entitlement (entitlement_id) WHERE NOT is_deleted;

CREATE TABLE identity.member_role (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    member_id   uuid         NOT NULL,
    role_id     uuid         NOT NULL,
    store_id    uuid,                                  -- logical ref -> store.store (NULL = platform-wide)
    granted_at  timestamptz  NOT NULL DEFAULT now(),
    CONSTRAINT pk_member_role PRIMARY KEY (id),
    CONSTRAINT fk_member_role_member FOREIGN KEY (member_id) REFERENCES identity.member (id),
    CONSTRAINT fk_member_role_role FOREIGN KEY (role_id) REFERENCES identity.role (id)
);
CREATE UNIQUE INDEX uq_member_role_scope ON identity.member_role
    (member_id, role_id, COALESCE(store_id, '00000000-0000-0000-0000-000000000000'::uuid))
    WHERE NOT is_deleted;
CREATE INDEX ix_member_role_role_id ON identity.member_role (role_id) WHERE NOT is_deleted;
CREATE INDEX ix_member_role_store_id ON identity.member_role (store_id) WHERE store_id IS NOT NULL AND NOT is_deleted;

CREATE TABLE identity.member_entitlement (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    member_id       uuid         NOT NULL,
    entitlement_id  uuid         NOT NULL,
    granted_at      timestamptz  NOT NULL DEFAULT now(),
    expires_at      timestamptz,
    CONSTRAINT pk_member_entitlement PRIMARY KEY (id),
    CONSTRAINT fk_member_entitlement_member FOREIGN KEY (member_id) REFERENCES identity.member (id),
    CONSTRAINT fk_member_entitlement_entitlement FOREIGN KEY (entitlement_id) REFERENCES identity.entitlement (id)
);
CREATE UNIQUE INDEX uq_member_entitlement ON identity.member_entitlement (member_id, entitlement_id) WHERE NOT is_deleted;
CREATE INDEX ix_member_entitlement_entitlement_id ON identity.member_entitlement (entitlement_id) WHERE NOT is_deleted;

CREATE TABLE identity.address (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    member_id        uuid          NOT NULL,
    label            varchar(40),
    recipient_name   varchar(120)  NOT NULL,
    phone            varchar(20)   NOT NULL,
    line1            varchar(200)  NOT NULL,
    line2            varchar(200),
    postal_area_id   uuid          NOT NULL,
    is_default       boolean       NOT NULL DEFAULT false,
    CONSTRAINT pk_address PRIMARY KEY (id),
    CONSTRAINT fk_address_member FOREIGN KEY (member_id) REFERENCES identity.member (id),
    CONSTRAINT fk_address_postal_area FOREIGN KEY (postal_area_id) REFERENCES ref.postal_area (id)
);
CREATE UNIQUE INDEX uq_address_default_per_member ON identity.address (member_id)
    WHERE is_default AND NOT is_deleted;
CREATE INDEX ix_address_member_id ON identity.address (member_id) WHERE NOT is_deleted;
CREATE INDEX ix_address_postal_area_id ON identity.address (postal_area_id) WHERE NOT is_deleted;

-- =====================================================================
-- SCHEMA store
-- =====================================================================
CREATE TABLE store.store (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    code                 varchar(30)  NOT NULL,
    name                 varchar(120) NOT NULL,
    default_currency_id  uuid         NOT NULL,
    status               varchar(20)  NOT NULL DEFAULT 'ACTIVE',
    CONSTRAINT pk_store PRIMARY KEY (id),
    CONSTRAINT fk_store_default_currency FOREIGN KEY (default_currency_id) REFERENCES ref.currency (id),
    CONSTRAINT ck_store_status CHECK (status IN ('ACTIVE','INACTIVE'))
);
CREATE UNIQUE INDEX uq_store_code ON store.store (code) WHERE NOT is_deleted;
CREATE INDEX ix_store_default_currency_id ON store.store (default_currency_id) WHERE NOT is_deleted;

CREATE TABLE store.store_policy (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    store_id                         uuid          NOT NULL,
    effective_from                   date          NOT NULL,
    effective_to                     date,
    return_allowed                   boolean       NOT NULL DEFAULT true,
    return_window_days               smallint,
    free_shipping_threshold_amount   numeric(12,2),
    cod_allowed                      boolean       NOT NULL DEFAULT false,
    tax_inclusive_pricing            boolean       NOT NULL DEFAULT true,
    max_item_quantity_per_line       smallint      NOT NULL DEFAULT 10,
    gift_point_value_amount          numeric(12,4) NOT NULL DEFAULT 0,
    points_earn_rate                 numeric(8,4)  NOT NULL DEFAULT 0,
    CONSTRAINT pk_store_policy PRIMARY KEY (id),
    CONSTRAINT fk_store_policy_store FOREIGN KEY (store_id) REFERENCES store.store (id),
    CONSTRAINT ck_store_policy_period CHECK (effective_to IS NULL OR effective_to >= effective_from),
    CONSTRAINT ck_store_policy_return CHECK (NOT return_allowed OR return_window_days IS NOT NULL),
    CONSTRAINT ck_store_policy_amounts CHECK (
        (free_shipping_threshold_amount IS NULL OR free_shipping_threshold_amount >= 0)
        AND gift_point_value_amount >= 0 AND points_earn_rate >= 0 AND max_item_quantity_per_line > 0),
    CONSTRAINT ex_store_policy_no_overlap EXCLUDE USING gist
        (store_id WITH =, daterange(effective_from, effective_to, '[]') WITH &&)
        WHERE (NOT is_deleted)
);
CREATE INDEX ix_store_policy_store_effective ON store.store_policy (store_id, effective_from DESC) WHERE NOT is_deleted;

CREATE TABLE store.sales_catalog (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    code                     varchar(40)  NOT NULL,
    name                     varchar(120) NOT NULL,
    description              varchar(500),
    required_entitlement_id  uuid,                      -- logical ref -> identity.entitlement (NULL = public)
    status                   varchar(20)  NOT NULL DEFAULT 'ACTIVE',
    CONSTRAINT pk_sales_catalog PRIMARY KEY (id),
    CONSTRAINT ck_sales_catalog_status CHECK (status IN ('ACTIVE','INACTIVE'))
);
CREATE UNIQUE INDEX uq_sales_catalog_code ON store.sales_catalog (code) WHERE NOT is_deleted;
CREATE INDEX ix_sales_catalog_required_entitlement_id ON store.sales_catalog (required_entitlement_id)
    WHERE required_entitlement_id IS NOT NULL AND NOT is_deleted;

CREATE TABLE store.store_sales_catalog (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    store_id          uuid NOT NULL,
    sales_catalog_id  uuid NOT NULL,
    CONSTRAINT pk_store_sales_catalog PRIMARY KEY (id),
    CONSTRAINT fk_store_sales_catalog_store FOREIGN KEY (store_id) REFERENCES store.store (id),
    CONSTRAINT fk_store_sales_catalog_catalog FOREIGN KEY (sales_catalog_id) REFERENCES store.sales_catalog (id)
);
CREATE UNIQUE INDEX uq_store_sales_catalog ON store.store_sales_catalog (store_id, sales_catalog_id) WHERE NOT is_deleted;
CREATE INDEX ix_store_sales_catalog_catalog_id ON store.store_sales_catalog (sales_catalog_id) WHERE NOT is_deleted;

-- =====================================================================
-- SCHEMA engagement : wishlist and followed writers
-- =====================================================================
CREATE TABLE engagement.wishlist (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    member_id  uuid NOT NULL,                           -- logical ref -> identity.member
    CONSTRAINT pk_wishlist PRIMARY KEY (id)
);
CREATE UNIQUE INDEX uq_wishlist_member ON engagement.wishlist (member_id) WHERE NOT is_deleted;

CREATE TABLE engagement.wishlist_item (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    wishlist_id                uuid          NOT NULL,
    book_id                    uuid          NOT NULL,  -- logical ref -> catalog.book
    price_when_added_amount    numeric(12,2),
    currency_id                uuid,
    CONSTRAINT pk_wishlist_item PRIMARY KEY (id),
    CONSTRAINT fk_wishlist_item_wishlist FOREIGN KEY (wishlist_id) REFERENCES engagement.wishlist (id),
    CONSTRAINT fk_wishlist_item_currency FOREIGN KEY (currency_id) REFERENCES ref.currency (id),
    CONSTRAINT ck_wishlist_item_price CHECK (
        (price_when_added_amount IS NULL AND currency_id IS NULL)
        OR (price_when_added_amount >= 0 AND currency_id IS NOT NULL))
);
CREATE UNIQUE INDEX uq_wishlist_item ON engagement.wishlist_item (wishlist_id, book_id) WHERE NOT is_deleted;
CREATE INDEX ix_wishlist_item_book_id ON engagement.wishlist_item (book_id) WHERE NOT is_deleted;
CREATE INDEX ix_wishlist_item_currency_id ON engagement.wishlist_item (currency_id) WHERE currency_id IS NOT NULL AND NOT is_deleted;

CREATE TABLE engagement.author_follow (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    member_id  uuid NOT NULL,                           -- logical ref -> identity.member
    author_id  uuid NOT NULL,                           -- logical ref -> catalog.author
    CONSTRAINT pk_author_follow PRIMARY KEY (id)
);
CREATE UNIQUE INDEX uq_author_follow ON engagement.author_follow (member_id, author_id) WHERE NOT is_deleted;
CREATE INDEX ix_author_follow_author_id ON engagement.author_follow (author_id) WHERE NOT is_deleted;

-- =====================================================================
-- SCHEMA notification
-- =====================================================================
CREATE TABLE notification.notification_template (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    code              varchar(60)  NOT NULL,
    channel           varchar(10)  NOT NULL,
    language_id       uuid         NOT NULL,
    subject_template  varchar(300),
    body_template     text         NOT NULL,
    CONSTRAINT pk_notification_template PRIMARY KEY (id),
    CONSTRAINT fk_notification_template_language FOREIGN KEY (language_id) REFERENCES ref.language (id),
    CONSTRAINT ck_notification_template_channel CHECK (channel IN ('EMAIL','SMS','PUSH'))
);
CREATE UNIQUE INDEX uq_notification_template ON notification.notification_template (code, channel, language_id) WHERE NOT is_deleted;
CREATE INDEX ix_notification_template_language_id ON notification.notification_template (language_id) WHERE NOT is_deleted;

CREATE TABLE notification.notification (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    notification_template_id  uuid          NOT NULL,
    member_id                 uuid,                     -- logical ref -> identity.member
    recipient_address         varchar(255)  NOT NULL,
    payload                   jsonb         NOT NULL DEFAULT '{}'::jsonb,
    status                    varchar(10)   NOT NULL DEFAULT 'PENDING',
    attempt_count             smallint      NOT NULL DEFAULT 0,
    sent_at                   timestamptz,
    failure_reason            varchar(300),
    related_entity_type       varchar(30),
    related_entity_id         uuid,
    CONSTRAINT pk_notification PRIMARY KEY (id),
    CONSTRAINT fk_notification_template FOREIGN KEY (notification_template_id) REFERENCES notification.notification_template (id),
    CONSTRAINT ck_notification_status CHECK (status IN ('PENDING','SENT','FAILED'))
);
CREATE INDEX ix_notification_template_id ON notification.notification (notification_template_id) WHERE NOT is_deleted;
CREATE INDEX ix_notification_pending ON notification.notification (created_at) WHERE status = 'PENDING' AND NOT is_deleted;
CREATE INDEX ix_notification_member_history ON notification.notification (member_id, created_at DESC)
    WHERE member_id IS NOT NULL AND NOT is_deleted;
CREATE INDEX ix_notification_related_entity ON notification.notification (related_entity_type, related_entity_id)
    WHERE related_entity_id IS NOT NULL AND NOT is_deleted;

-- =====================================================================
-- SCHEMA platform : audit log (append-only)
-- =====================================================================
CREATE TABLE platform.audit_log (
    LIKE platform.audit_base_append INCLUDING DEFAULTS,   -- created_at = occurred_at, created_by = actor
    schema_name     varchar(40)  NOT NULL,
    table_name      varchar(60)  NOT NULL,
    entity_id       uuid         NOT NULL,
    action          varchar(12)  NOT NULL,
    changed_values  jsonb,
    CONSTRAINT pk_audit_log PRIMARY KEY (id),
    CONSTRAINT ck_audit_log_action CHECK (action IN ('INSERT','UPDATE','SOFT_DELETE','RESTORE'))
);
CREATE INDEX ix_audit_log_entity ON platform.audit_log (schema_name, table_name, entity_id, created_at DESC);
CREATE INDEX ix_audit_log_actor ON platform.audit_log (created_by, created_at DESC);

-- =====================================================================
-- Outbox / inbox tables in every context schema
-- =====================================================================
CALL platform.create_messaging_tables('identity');
CALL platform.create_messaging_tables('store');
CALL platform.create_messaging_tables('catalog');
CALL platform.create_messaging_tables('review');
CALL platform.create_messaging_tables('engagement');
CALL platform.create_messaging_tables('recommendation');
CALL platform.create_messaging_tables('cart');
CALL platform.create_messaging_tables('ordering');
CALL platform.create_messaging_tables('promotion');
CALL platform.create_messaging_tables('payment');
CALL platform.create_messaging_tables('fulfilment');
CALL platform.create_messaging_tables('notification');

-- =====================================================================
-- Seed data (idempotent)
-- =====================================================================
INSERT INTO ref.currency (code, name, minor_unit) VALUES ('INR', 'Indian Rupee', 2), ('USD', 'US Dollar', 2)
ON CONFLICT (code) WHERE NOT is_deleted DO NOTHING;

INSERT INTO ref.language (iso_code, name) VALUES
    ('en', 'English'), ('hi', 'Hindi'), ('ta', 'Tamil'), ('te', 'Telugu'), ('bn', 'Bengali'), ('mr', 'Marathi')
ON CONFLICT (iso_code) WHERE NOT is_deleted DO NOTHING;

INSERT INTO ref.book_format (code, name, is_digital) VALUES
    ('PAPERBACK', 'Paperback', false),
    ('HARDCOVER', 'Hard Cover', false),
    ('EBOOK',     'eBook',      true)
ON CONFLICT (code) WHERE NOT is_deleted DO NOTHING;

INSERT INTO ref.country (iso2, name) VALUES ('IN', 'India')
ON CONFLICT (iso2) WHERE NOT is_deleted DO NOTHING;

INSERT INTO identity.role (code, name, description) VALUES
    ('CUSTOMER',        'Customer',         'Registered buyer'),
    ('STORE_ADMIN',     'Store Admin',      'Manages stores, catalogs and policies'),
    ('CATALOG_MANAGER', 'Catalog Manager',  'Maintains books, categories and prices'),
    ('SUPPORT',         'Customer Support', 'Handles orders, returns and refunds'),
    ('MODERATOR',       'Moderator',        'Moderates reviews'),
    ('PLATFORM_ADMIN',  'Platform Admin',   'Manages users, roles and configuration')
ON CONFLICT (code) WHERE NOT is_deleted DO NOTHING;

-- =====================================================================
-- Attach audit / version / append-only triggers (must run after all tables exist)
-- =====================================================================
CALL platform.attach_audit_triggers('ref');
CALL platform.attach_audit_triggers('identity');
CALL platform.attach_audit_triggers('store');
CALL platform.attach_audit_triggers('engagement');
CALL platform.attach_audit_triggers('notification');
CALL platform.attach_audit_triggers('platform');



-- ===== 002_catalog.sql =====
-- =====================================================================
-- 002_catalog.sql
-- Catalog + recommendation contexts
--   * schema catalog        : publisher, author, category, book, edition, price
--   * schema recommendation : taste profile, bestsellers, up-sell / cross-sell
-- Depends on: 001_users.sql
-- =====================================================================


-- =====================================================================
-- SCHEMA catalog
-- =====================================================================
CREATE TABLE catalog.publisher (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    name           varchar(200) NOT NULL,
    slug           varchar(220) NOT NULL,
    website_url    varchar(300),
    contact_email  citext,
    description    text,
    CONSTRAINT pk_publisher PRIMARY KEY (id)
);
CREATE UNIQUE INDEX uq_publisher_slug ON catalog.publisher (slug) WHERE NOT is_deleted;
CREATE UNIQUE INDEX uq_publisher_name ON catalog.publisher (lower(name)) WHERE NOT is_deleted;

CREATE TABLE catalog.author (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    display_name  varchar(200) NOT NULL,
    slug          varchar(220) NOT NULL,
    biography     text,
    photo_url     varchar(500),
    CONSTRAINT pk_author PRIMARY KEY (id)
);
CREATE UNIQUE INDEX uq_author_slug ON catalog.author (slug) WHERE NOT is_deleted;
CREATE INDEX ix_author_display_name_trgm ON catalog.author USING gin (display_name gin_trgm_ops) WHERE NOT is_deleted;

CREATE TABLE catalog.category (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    parent_category_id  uuid,
    name                varchar(100) NOT NULL,
    slug                varchar(120) NOT NULL,
    sort_order          int          NOT NULL DEFAULT 0,
    CONSTRAINT pk_category PRIMARY KEY (id),
    CONSTRAINT fk_category_parent FOREIGN KEY (parent_category_id) REFERENCES catalog.category (id),
    CONSTRAINT ck_category_not_own_parent CHECK (parent_category_id IS NULL OR parent_category_id <> id)
);
CREATE UNIQUE INDEX uq_category_slug ON catalog.category (slug) WHERE NOT is_deleted;
CREATE UNIQUE INDEX uq_category_sibling_name ON catalog.category
    (COALESCE(parent_category_id, '00000000-0000-0000-0000-000000000000'::uuid), lower(name))
    WHERE NOT is_deleted;
CREATE INDEX ix_category_parent_sort ON catalog.category (parent_category_id, sort_order) WHERE NOT is_deleted;

CREATE TABLE catalog.book (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    title            varchar(300) NOT NULL,
    subtitle         varchar(300),
    slug             varchar(320) NOT NULL,
    description      text,
    publisher_id     uuid         NOT NULL,
    cover_image_url  varchar(500),
    status           varchar(20)  NOT NULL DEFAULT 'DRAFT',
    published_at     timestamptz,
    CONSTRAINT pk_book PRIMARY KEY (id),
    CONSTRAINT fk_book_publisher FOREIGN KEY (publisher_id) REFERENCES catalog.publisher (id),
    CONSTRAINT ck_book_status CHECK (status IN ('DRAFT','PUBLISHED','UNPUBLISHED','DISCONTINUED'))
);
CREATE UNIQUE INDEX uq_book_slug ON catalog.book (slug) WHERE NOT is_deleted;
CREATE INDEX ix_book_publisher_status ON catalog.book (publisher_id, status) WHERE NOT is_deleted;
CREATE INDEX ix_book_status_published_at ON catalog.book (status, published_at DESC) WHERE NOT is_deleted;
CREATE INDEX ix_book_title_trgm ON catalog.book USING gin (title gin_trgm_ops) WHERE NOT is_deleted;
CREATE INDEX ix_book_fulltext ON catalog.book USING gin (
    to_tsvector('simple', coalesce(title, '') || ' ' || coalesce(subtitle, '') || ' ' || coalesce(description, '')))
    WHERE NOT is_deleted;

CREATE TABLE catalog.book_author (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    book_id       uuid     NOT NULL,
    author_id     uuid     NOT NULL,
    author_order  smallint NOT NULL DEFAULT 1,
    CONSTRAINT pk_book_author PRIMARY KEY (id),
    CONSTRAINT fk_book_author_book FOREIGN KEY (book_id) REFERENCES catalog.book (id),
    CONSTRAINT fk_book_author_author FOREIGN KEY (author_id) REFERENCES catalog.author (id),
    CONSTRAINT ck_book_author_order CHECK (author_order > 0)
);
CREATE UNIQUE INDEX uq_book_author ON catalog.book_author (book_id, author_id) WHERE NOT is_deleted;
CREATE UNIQUE INDEX uq_book_author_order ON catalog.book_author (book_id, author_order) WHERE NOT is_deleted;
CREATE INDEX ix_book_author_author_book ON catalog.book_author (author_id, book_id) WHERE NOT is_deleted;

CREATE TABLE catalog.book_category (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    book_id      uuid    NOT NULL,
    category_id  uuid    NOT NULL,
    is_primary   boolean NOT NULL DEFAULT false,
    CONSTRAINT pk_book_category PRIMARY KEY (id),
    CONSTRAINT fk_book_category_book FOREIGN KEY (book_id) REFERENCES catalog.book (id),
    CONSTRAINT fk_book_category_category FOREIGN KEY (category_id) REFERENCES catalog.category (id)
);
CREATE UNIQUE INDEX uq_book_category ON catalog.book_category (book_id, category_id) WHERE NOT is_deleted;
CREATE UNIQUE INDEX uq_book_category_primary ON catalog.book_category (book_id) WHERE is_primary AND NOT is_deleted;
CREATE INDEX ix_book_category_category_book ON catalog.book_category (category_id, book_id) WHERE NOT is_deleted;

CREATE TABLE catalog.edition (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    book_id              uuid        NOT NULL,
    format_id            uuid        NOT NULL,
    language_id          uuid        NOT NULL,
    isbn13               char(13)    NOT NULL,
    page_count           int,
    weight_grams         int,
    publication_date     date,
    availability_status  varchar(20) NOT NULL DEFAULT 'IN_STOCK',
    CONSTRAINT pk_edition PRIMARY KEY (id),
    CONSTRAINT fk_edition_book FOREIGN KEY (book_id) REFERENCES catalog.book (id),
    CONSTRAINT fk_edition_format FOREIGN KEY (format_id) REFERENCES ref.book_format (id),
    CONSTRAINT fk_edition_language FOREIGN KEY (language_id) REFERENCES ref.language (id),
    CONSTRAINT ck_edition_isbn13 CHECK (isbn13 ~ '^[0-9]{13}$'),
    CONSTRAINT ck_edition_page_count CHECK (page_count IS NULL OR page_count > 0),
    CONSTRAINT ck_edition_weight CHECK (weight_grams IS NULL OR weight_grams > 0),
    CONSTRAINT ck_edition_availability CHECK (availability_status IN ('IN_STOCK','OUT_OF_STOCK','PRE_ORDER','DISCONTINUED'))
);
CREATE UNIQUE INDEX uq_edition_isbn13 ON catalog.edition (isbn13) WHERE NOT is_deleted;
CREATE INDEX ix_edition_book_format_language ON catalog.edition (book_id, format_id, language_id) WHERE NOT is_deleted;
CREATE INDEX ix_edition_format_id ON catalog.edition (format_id) WHERE NOT is_deleted;
CREATE INDEX ix_edition_filters ON catalog.edition (language_id, format_id, availability_status) WHERE NOT is_deleted;

CREATE TABLE catalog.edition_price (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    edition_id   uuid          NOT NULL,
    currency_id  uuid          NOT NULL,
    amount       numeric(12,2) NOT NULL,
    valid_from   timestamptz   NOT NULL DEFAULT now(),
    valid_to     timestamptz,
    CONSTRAINT pk_edition_price PRIMARY KEY (id),
    CONSTRAINT fk_edition_price_edition FOREIGN KEY (edition_id) REFERENCES catalog.edition (id),
    CONSTRAINT fk_edition_price_currency FOREIGN KEY (currency_id) REFERENCES ref.currency (id),
    CONSTRAINT ck_edition_price_amount CHECK (amount >= 0),
    CONSTRAINT ck_edition_price_period CHECK (valid_to IS NULL OR valid_to > valid_from),
    CONSTRAINT ex_edition_price_no_overlap EXCLUDE USING gist
        (edition_id WITH =, currency_id WITH =, tstzrange(valid_from, valid_to) WITH &&)
        WHERE (NOT is_deleted)
);
CREATE UNIQUE INDEX uq_edition_price_current ON catalog.edition_price (edition_id, currency_id)
    WHERE valid_to IS NULL AND NOT is_deleted;
CREATE INDEX ix_edition_price_history ON catalog.edition_price (edition_id, currency_id, valid_from DESC) WHERE NOT is_deleted;
CREATE INDEX ix_edition_price_currency_id ON catalog.edition_price (currency_id) WHERE NOT is_deleted;
CREATE INDEX ix_edition_price_current_amount ON catalog.edition_price (currency_id, amount)
    WHERE valid_to IS NULL AND NOT is_deleted;

CREATE TABLE catalog.sales_catalog_book (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    sales_catalog_id  uuid NOT NULL,                    -- logical ref -> store.sales_catalog
    book_id           uuid NOT NULL,
    CONSTRAINT pk_sales_catalog_book PRIMARY KEY (id),
    CONSTRAINT fk_sales_catalog_book_book FOREIGN KEY (book_id) REFERENCES catalog.book (id)
);
CREATE UNIQUE INDEX uq_sales_catalog_book ON catalog.sales_catalog_book (sales_catalog_id, book_id) WHERE NOT is_deleted;
CREATE INDEX ix_sales_catalog_book_book_id ON catalog.sales_catalog_book (book_id) WHERE NOT is_deleted;

-- =====================================================================
-- SCHEMA recommendation
-- =====================================================================
CREATE TABLE recommendation.taste_profile (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    member_id        uuid NOT NULL,                     -- logical ref -> identity.member
    last_rebuilt_at  timestamptz,
    CONSTRAINT pk_taste_profile PRIMARY KEY (id)
);
CREATE UNIQUE INDEX uq_taste_profile_member ON recommendation.taste_profile (member_id) WHERE NOT is_deleted;

CREATE TABLE recommendation.category_affinity (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    taste_profile_id  uuid         NOT NULL,
    category_id       uuid         NOT NULL,            -- logical ref -> catalog.category
    score             numeric(8,4) NOT NULL,
    CONSTRAINT pk_category_affinity PRIMARY KEY (id),
    CONSTRAINT fk_category_affinity_profile FOREIGN KEY (taste_profile_id) REFERENCES recommendation.taste_profile (id)
);
CREATE UNIQUE INDEX uq_category_affinity ON recommendation.category_affinity (taste_profile_id, category_id) WHERE NOT is_deleted;
CREATE INDEX ix_category_affinity_top ON recommendation.category_affinity (taste_profile_id, score DESC) WHERE NOT is_deleted;
CREATE INDEX ix_category_affinity_category_id ON recommendation.category_affinity (category_id) WHERE NOT is_deleted;

CREATE TABLE recommendation.author_affinity (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    taste_profile_id  uuid         NOT NULL,
    author_id         uuid         NOT NULL,            -- logical ref -> catalog.author
    score             numeric(8,4) NOT NULL,
    CONSTRAINT pk_author_affinity PRIMARY KEY (id),
    CONSTRAINT fk_author_affinity_profile FOREIGN KEY (taste_profile_id) REFERENCES recommendation.taste_profile (id)
);
CREATE UNIQUE INDEX uq_author_affinity ON recommendation.author_affinity (taste_profile_id, author_id) WHERE NOT is_deleted;
CREATE INDEX ix_author_affinity_top ON recommendation.author_affinity (taste_profile_id, score DESC) WHERE NOT is_deleted;
CREATE INDEX ix_author_affinity_author_id ON recommendation.author_affinity (author_id) WHERE NOT is_deleted;

CREATE TABLE recommendation.bestseller_list (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    window_type   varchar(10) NOT NULL,
    window_start  date        NOT NULL,
    window_end    date        NOT NULL,
    category_id   uuid,                                 -- logical ref -> catalog.category (NULL = overall)
    generated_at  timestamptz NOT NULL DEFAULT now(),
    CONSTRAINT pk_bestseller_list PRIMARY KEY (id),
    CONSTRAINT ck_bestseller_list_window_type CHECK (window_type IN ('WEEK','MONTH')),
    CONSTRAINT ck_bestseller_list_window CHECK (window_end >= window_start)
);
CREATE UNIQUE INDEX uq_bestseller_list_window ON recommendation.bestseller_list
    (window_type, window_start, COALESCE(category_id, '00000000-0000-0000-0000-000000000000'::uuid))
    WHERE NOT is_deleted;
CREATE INDEX ix_bestseller_list_category_id ON recommendation.bestseller_list (category_id)
    WHERE category_id IS NOT NULL AND NOT is_deleted;

CREATE TABLE recommendation.bestseller_entry (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    bestseller_list_id  uuid NOT NULL,
    book_id             uuid NOT NULL,                  -- logical ref -> catalog.book
    rank                int  NOT NULL,
    sales_count         int  NOT NULL,
    CONSTRAINT pk_bestseller_entry PRIMARY KEY (id),
    CONSTRAINT fk_bestseller_entry_list FOREIGN KEY (bestseller_list_id) REFERENCES recommendation.bestseller_list (id),
    CONSTRAINT ck_bestseller_entry_values CHECK (rank > 0 AND sales_count >= 0)
);
CREATE UNIQUE INDEX uq_bestseller_entry_rank ON recommendation.bestseller_entry (bestseller_list_id, rank) WHERE NOT is_deleted;
CREATE UNIQUE INDEX uq_bestseller_entry_book ON recommendation.bestseller_entry (bestseller_list_id, book_id) WHERE NOT is_deleted;
CREATE INDEX ix_bestseller_entry_book_id ON recommendation.bestseller_entry (book_id) WHERE NOT is_deleted;

CREATE TABLE recommendation.related_book (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    book_id          uuid        NOT NULL,              -- logical ref -> catalog.book
    related_book_id  uuid        NOT NULL,              -- logical ref -> catalog.book
    relation_type    varchar(15) NOT NULL,
    sort_order       int         NOT NULL DEFAULT 0,
    CONSTRAINT pk_related_book PRIMARY KEY (id),
    CONSTRAINT ck_related_book_type CHECK (relation_type IN ('UPSELL','CROSS_SELL')),
    CONSTRAINT ck_related_book_distinct CHECK (book_id <> related_book_id)
);
CREATE UNIQUE INDEX uq_related_book ON recommendation.related_book (book_id, related_book_id, relation_type) WHERE NOT is_deleted;
CREATE INDEX ix_related_book_lookup ON recommendation.related_book (book_id, relation_type, sort_order) WHERE NOT is_deleted;
CREATE INDEX ix_related_book_related_book_id ON recommendation.related_book (related_book_id) WHERE NOT is_deleted;

-- =====================================================================
-- Triggers (audit / version / append-only)
-- =====================================================================
CALL platform.attach_audit_triggers('catalog');
CALL platform.attach_audit_triggers('recommendation');



-- ===== 003_orders.sql =====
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



-- ===== 004_payments.sql =====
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



-- ===== 005_shipping.sql =====
-- =====================================================================
-- 005_shipping.sql
-- Fulfilment (shipping) context
--   * carriers, shipping methods, zones, rate cards / rules
--   * shipments, shipment items, tracking events
--   * return shipments (reverse logistics)
--   * digital (eBook) entitlements and download log
-- Depends on: 001_users.sql
-- order_id / order_line_id / return_request_id / store_id / member_id are
-- logical references (no FK) to other contexts.
-- =====================================================================


CREATE TABLE fulfilment.carrier (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    code                   varchar(30)  NOT NULL,
    name                   varchar(100) NOT NULL,
    tracking_url_template  varchar(300),
    status                 varchar(15)  NOT NULL DEFAULT 'ACTIVE',
    CONSTRAINT pk_carrier PRIMARY KEY (id),
    CONSTRAINT ck_carrier_status CHECK (status IN ('ACTIVE','INACTIVE'))
);
CREATE UNIQUE INDEX uq_carrier_code ON fulfilment.carrier (code) WHERE NOT is_deleted;

CREATE TABLE fulfilment.shipping_method (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    code    varchar(30) NOT NULL,
    name    varchar(80) NOT NULL,
    status  varchar(15) NOT NULL DEFAULT 'ACTIVE',
    CONSTRAINT pk_shipping_method PRIMARY KEY (id),
    CONSTRAINT ck_shipping_method_status CHECK (status IN ('ACTIVE','INACTIVE'))
);
CREATE UNIQUE INDEX uq_shipping_method_code ON fulfilment.shipping_method (code) WHERE NOT is_deleted;

CREATE TABLE fulfilment.shipping_zone (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    code  varchar(30)  NOT NULL,
    name  varchar(100) NOT NULL,
    CONSTRAINT pk_shipping_zone PRIMARY KEY (id)
);
CREATE UNIQUE INDEX uq_shipping_zone_code ON fulfilment.shipping_zone (code) WHERE NOT is_deleted;

CREATE TABLE fulfilment.zone_postal_area (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    shipping_zone_id  uuid NOT NULL,
    postal_area_id    uuid NOT NULL,
    CONSTRAINT pk_zone_postal_area PRIMARY KEY (id),
    CONSTRAINT fk_zone_postal_area_zone FOREIGN KEY (shipping_zone_id) REFERENCES fulfilment.shipping_zone (id),
    CONSTRAINT fk_zone_postal_area_postal FOREIGN KEY (postal_area_id) REFERENCES ref.postal_area (id)
);
-- a postal area belongs to exactly one zone => zones never overlap
CREATE UNIQUE INDEX uq_zone_postal_area_postal ON fulfilment.zone_postal_area (postal_area_id) WHERE NOT is_deleted;
CREATE INDEX ix_zone_postal_area_zone_id ON fulfilment.zone_postal_area (shipping_zone_id) WHERE NOT is_deleted;

CREATE TABLE fulfilment.rate_card (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    store_id     uuid         NOT NULL,                 -- logical ref -> store.store
    name         varchar(100) NOT NULL,
    currency_id  uuid         NOT NULL,
    valid_from   date         NOT NULL,
    valid_to     date,
    status       varchar(15)  NOT NULL DEFAULT 'ACTIVE',
    CONSTRAINT pk_rate_card PRIMARY KEY (id),
    CONSTRAINT fk_rate_card_currency FOREIGN KEY (currency_id) REFERENCES ref.currency (id),
    CONSTRAINT ck_rate_card_period CHECK (valid_to IS NULL OR valid_to >= valid_from),
    CONSTRAINT ck_rate_card_status CHECK (status IN ('ACTIVE','INACTIVE'))
);
CREATE UNIQUE INDEX uq_rate_card_store_from ON fulfilment.rate_card (store_id, valid_from) WHERE NOT is_deleted;
CREATE INDEX ix_rate_card_currency_id ON fulfilment.rate_card (currency_id) WHERE NOT is_deleted;

CREATE TABLE fulfilment.rate_rule (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    rate_card_id        uuid          NOT NULL,
    shipping_zone_id    uuid          NOT NULL,
    shipping_method_id  uuid          NOT NULL,
    min_weight_grams    int           NOT NULL,
    max_weight_grams    int           NOT NULL,
    price_amount        numeric(12,2) NOT NULL,
    sla_min_days        smallint      NOT NULL,
    sla_max_days        smallint      NOT NULL,
    CONSTRAINT pk_rate_rule PRIMARY KEY (id),
    CONSTRAINT fk_rate_rule_card FOREIGN KEY (rate_card_id) REFERENCES fulfilment.rate_card (id),
    CONSTRAINT fk_rate_rule_zone FOREIGN KEY (shipping_zone_id) REFERENCES fulfilment.shipping_zone (id),
    CONSTRAINT fk_rate_rule_method FOREIGN KEY (shipping_method_id) REFERENCES fulfilment.shipping_method (id),
    CONSTRAINT ck_rate_rule_weight CHECK (min_weight_grams >= 0 AND max_weight_grams > min_weight_grams),
    CONSTRAINT ck_rate_rule_price CHECK (price_amount >= 0),
    CONSTRAINT ck_rate_rule_sla CHECK (sla_min_days >= 0 AND sla_max_days >= sla_min_days),
    -- weight bands for the same card/zone/method must not overlap
    CONSTRAINT ex_rate_rule_weight_band EXCLUDE USING gist
        (rate_card_id WITH =, shipping_zone_id WITH =, shipping_method_id WITH =,
         int4range(min_weight_grams, max_weight_grams) WITH &&)
        WHERE (NOT is_deleted)
);
CREATE UNIQUE INDEX uq_rate_rule_band ON fulfilment.rate_rule
    (rate_card_id, shipping_zone_id, shipping_method_id, min_weight_grams) WHERE NOT is_deleted;
CREATE INDEX ix_rate_rule_lookup ON fulfilment.rate_rule
    (rate_card_id, shipping_zone_id, shipping_method_id, min_weight_grams, max_weight_grams) WHERE NOT is_deleted;
CREATE INDEX ix_rate_rule_zone_id ON fulfilment.rate_rule (shipping_zone_id) WHERE NOT is_deleted;
CREATE INDEX ix_rate_rule_method_id ON fulfilment.rate_rule (shipping_method_id) WHERE NOT is_deleted;

CREATE TABLE fulfilment.shipment (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    order_id                 uuid         NOT NULL,     -- logical ref -> ordering.customer_order
    shipment_number          varchar(30)  NOT NULL,
    shipping_address_id      uuid         NOT NULL,     -- logical ref -> ordering.order_address
    shipping_method_id       uuid         NOT NULL,
    carrier_id               uuid,
    tracking_number          varchar(60),
    status                   varchar(20)  NOT NULL DEFAULT 'CREATED',
    estimated_delivery_from  date,
    estimated_delivery_to    date,
    handed_over_at           timestamptz,
    delivered_at             timestamptz,
    CONSTRAINT pk_shipment PRIMARY KEY (id),
    CONSTRAINT fk_shipment_method FOREIGN KEY (shipping_method_id) REFERENCES fulfilment.shipping_method (id),
    CONSTRAINT fk_shipment_carrier FOREIGN KEY (carrier_id) REFERENCES fulfilment.carrier (id),
    CONSTRAINT ck_shipment_status CHECK (status IN
        ('CREATED','READY_TO_SHIP','HANDED_OVER','IN_TRANSIT','OUT_FOR_DELIVERY','DELIVERED',
         'DELIVERY_FAILED','RETURNED_TO_SENDER','CANCELLED')),
    CONSTRAINT ck_shipment_estimate CHECK (
        estimated_delivery_from IS NULL OR estimated_delivery_to IS NULL
        OR estimated_delivery_to >= estimated_delivery_from)
);
CREATE UNIQUE INDEX uq_shipment_number ON fulfilment.shipment (shipment_number) WHERE NOT is_deleted;
CREATE UNIQUE INDEX uq_shipment_carrier_tracking ON fulfilment.shipment (carrier_id, tracking_number)
    WHERE tracking_number IS NOT NULL AND NOT is_deleted;
CREATE INDEX ix_shipment_order_id ON fulfilment.shipment (order_id) WHERE NOT is_deleted;
CREATE INDEX ix_shipment_method_id ON fulfilment.shipment (shipping_method_id) WHERE NOT is_deleted;
CREATE INDEX ix_shipment_carrier_id ON fulfilment.shipment (carrier_id) WHERE carrier_id IS NOT NULL AND NOT is_deleted;
CREATE INDEX ix_shipment_open ON fulfilment.shipment (status, updated_at)
    WHERE status NOT IN ('DELIVERED','CANCELLED','RETURNED_TO_SENDER') AND NOT is_deleted;

CREATE TABLE fulfilment.shipment_item (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    shipment_id    uuid NOT NULL,
    order_line_id  uuid NOT NULL,                       -- logical ref -> ordering.order_line
    quantity       int  NOT NULL,
    CONSTRAINT pk_shipment_item PRIMARY KEY (id),
    CONSTRAINT fk_shipment_item_shipment FOREIGN KEY (shipment_id) REFERENCES fulfilment.shipment (id),
    CONSTRAINT ck_shipment_item_quantity CHECK (quantity > 0)
);
CREATE UNIQUE INDEX uq_shipment_item ON fulfilment.shipment_item (shipment_id, order_line_id) WHERE NOT is_deleted;
CREATE INDEX ix_shipment_item_order_line_id ON fulfilment.shipment_item (order_line_id) WHERE NOT is_deleted;

CREATE TABLE fulfilment.tracking_event (
    LIKE platform.audit_base_append INCLUDING DEFAULTS,  -- created_at = time received
    shipment_id          uuid         NOT NULL,
    status               varchar(20)  NOT NULL,
    location             varchar(150),
    carrier_status_code  varchar(40),
    description          varchar(300),
    occurred_at          timestamptz  NOT NULL,          -- carrier time
    CONSTRAINT pk_tracking_event PRIMARY KEY (id),
    CONSTRAINT fk_tracking_event_shipment FOREIGN KEY (shipment_id) REFERENCES fulfilment.shipment (id),
    CONSTRAINT ck_tracking_event_status CHECK (status IN
        ('CREATED','READY_TO_SHIP','HANDED_OVER','IN_TRANSIT','OUT_FOR_DELIVERY','DELIVERED',
         'DELIVERY_FAILED','RETURNED_TO_SENDER','CANCELLED'))
);
CREATE UNIQUE INDEX uq_tracking_event_carrier ON fulfilment.tracking_event (shipment_id, carrier_status_code, occurred_at);
CREATE INDEX ix_tracking_event_timeline ON fulfilment.tracking_event (shipment_id, occurred_at DESC);

CREATE TABLE fulfilment.return_shipment (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    return_request_id       uuid         NOT NULL,      -- logical ref -> ordering.return_request
    return_shipment_number  varchar(30)  NOT NULL,
    pickup_address_id       uuid         NOT NULL,      -- logical ref -> ordering.order_address
    carrier_id              uuid,
    tracking_number         varchar(60),
    status                  varchar(20)  NOT NULL DEFAULT 'PICKUP_SCHEDULED',
    pickup_scheduled_for    timestamptz,
    received_at             timestamptz,
    CONSTRAINT pk_return_shipment PRIMARY KEY (id),
    CONSTRAINT fk_return_shipment_carrier FOREIGN KEY (carrier_id) REFERENCES fulfilment.carrier (id),
    CONSTRAINT ck_return_shipment_status CHECK (status IN
        ('PICKUP_SCHEDULED','IN_TRANSIT','RECEIVED','CANCELLED'))
);
CREATE UNIQUE INDEX uq_return_shipment_number ON fulfilment.return_shipment (return_shipment_number) WHERE NOT is_deleted;
CREATE UNIQUE INDEX uq_return_shipment_request ON fulfilment.return_shipment (return_request_id) WHERE NOT is_deleted;
CREATE UNIQUE INDEX uq_return_shipment_carrier_tracking ON fulfilment.return_shipment (carrier_id, tracking_number)
    WHERE tracking_number IS NOT NULL AND NOT is_deleted;
CREATE INDEX ix_return_shipment_carrier_id ON fulfilment.return_shipment (carrier_id)
    WHERE carrier_id IS NOT NULL AND NOT is_deleted;

CREATE TABLE fulfilment.return_shipment_item (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    return_shipment_id  uuid NOT NULL,
    return_line_id      uuid NOT NULL,                  -- logical ref -> ordering.return_line
    quantity            int  NOT NULL,
    CONSTRAINT pk_return_shipment_item PRIMARY KEY (id),
    CONSTRAINT fk_return_shipment_item_shipment FOREIGN KEY (return_shipment_id) REFERENCES fulfilment.return_shipment (id),
    CONSTRAINT ck_return_shipment_item_quantity CHECK (quantity > 0)
);
CREATE UNIQUE INDEX uq_return_shipment_item ON fulfilment.return_shipment_item (return_shipment_id, return_line_id) WHERE NOT is_deleted;
CREATE INDEX ix_return_shipment_item_line_id ON fulfilment.return_shipment_item (return_line_id) WHERE NOT is_deleted;

CREATE TABLE fulfilment.return_tracking_event (
    LIKE platform.audit_base_append INCLUDING DEFAULTS,
    return_shipment_id   uuid         NOT NULL,
    status               varchar(20)  NOT NULL,
    location             varchar(150),
    carrier_status_code  varchar(40),
    occurred_at          timestamptz  NOT NULL,
    CONSTRAINT pk_return_tracking_event PRIMARY KEY (id),
    CONSTRAINT fk_return_tracking_event_shipment FOREIGN KEY (return_shipment_id) REFERENCES fulfilment.return_shipment (id),
    CONSTRAINT ck_return_tracking_event_status CHECK (status IN
        ('PICKUP_SCHEDULED','IN_TRANSIT','RECEIVED','CANCELLED'))
);
CREATE INDEX ix_return_tracking_event_timeline ON fulfilment.return_tracking_event (return_shipment_id, occurred_at DESC);

CREATE TABLE fulfilment.digital_entitlement (
    LIKE platform.audit_base INCLUDING DEFAULTS,
    order_line_id  uuid         NOT NULL,               -- logical ref -> ordering.order_line
    member_id      uuid         NOT NULL,               -- logical ref -> identity.member
    edition_id     uuid         NOT NULL,               -- logical ref -> catalog.edition
    status         varchar(10)  NOT NULL DEFAULT 'ACTIVE',
    granted_at     timestamptz  NOT NULL DEFAULT now(),
    expires_at     timestamptz,
    revoked_at     timestamptz,
    max_downloads  int,
    CONSTRAINT pk_digital_entitlement PRIMARY KEY (id),
    CONSTRAINT ck_digital_entitlement_status CHECK (status IN ('ACTIVE','REVOKED','EXPIRED')),
    CONSTRAINT ck_digital_entitlement_downloads CHECK (max_downloads IS NULL OR max_downloads > 0)
);
CREATE UNIQUE INDEX uq_digital_entitlement_line ON fulfilment.digital_entitlement (order_line_id) WHERE NOT is_deleted;
CREATE INDEX ix_digital_entitlement_member ON fulfilment.digital_entitlement (member_id, status) WHERE NOT is_deleted;
CREATE INDEX ix_digital_entitlement_edition_id ON fulfilment.digital_entitlement (edition_id) WHERE NOT is_deleted;

CREATE TABLE fulfilment.digital_download (
    LIKE platform.audit_base_append INCLUDING DEFAULTS,  -- created_at = download time
    digital_entitlement_id  uuid NOT NULL,
    ip_address              inet,
    CONSTRAINT pk_digital_download PRIMARY KEY (id),
    CONSTRAINT fk_digital_download_entitlement FOREIGN KEY (digital_entitlement_id)
        REFERENCES fulfilment.digital_entitlement (id)
);
CREATE INDEX ix_digital_download_entitlement ON fulfilment.digital_download (digital_entitlement_id, created_at DESC);

-- =====================================================================
-- Seed data
-- =====================================================================
INSERT INTO fulfilment.shipping_method (code, name) VALUES
    ('STANDARD', 'Standard Delivery'),
    ('EXPRESS',  'Express Delivery')
ON CONFLICT (code) WHERE NOT is_deleted DO NOTHING;

-- =====================================================================
-- Triggers (audit / version / append-only)
-- =====================================================================
CALL platform.attach_audit_triggers('fulfilment');



-- ===== 006_reviews.sql =====
-- =====================================================================
-- 006_reviews.sql
-- Review context
--   * review, review_moderation (append-only)
--   * derived rating summary (materialized view)
-- Depends on: 001_users.sql
-- book_id / member_id / order_id are logical references (no FK).
-- =====================================================================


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



-- ===== 007_coupons.sql =====
-- =====================================================================
-- 007_coupons.sql
-- Promotion context
--   * coupons, applicable categories, redemptions
--   * gift-points account + points ledger (append-only)
-- Depends on: 001_users.sql
-- member_id / order_id / category_id / store_id are logical references (no FK).
-- =====================================================================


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


