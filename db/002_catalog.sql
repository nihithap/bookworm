-- =====================================================================
-- 002_catalog.sql
-- Catalog + recommendation contexts
--   * schema catalog        : publisher, author, category, book, edition, price
--   * schema recommendation : taste profile, bestsellers, up-sell / cross-sell
-- Depends on: 001_users.sql
-- =====================================================================

BEGIN;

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

COMMIT;
