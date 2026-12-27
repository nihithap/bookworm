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

BEGIN;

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

COMMIT;
