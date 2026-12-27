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

BEGIN;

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

COMMIT;
