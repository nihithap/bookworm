# Book Worm: Spring Boot 3 Architecture

Sections 1 to 12 are the design (no POM files and no migrations). Section 13 records the services and controllers as built and where they differ from the design.

**Inputs**
- [`openapi.yaml`](../openapi.yaml): 145 operations, 23 tags, 177 schemas (the approved contract).
- [`docs/api-design.md`](api-design.md): conventions and behaviour rules.
- [`db/*.sql`](../db): 14 PostgreSQL schemas, 85 tables, validated on PG 16.4.

**Reading guide:** 1 Principles · 2 Technology baseline · 3 Module structure · 4 Package structure · 5 Layered architecture · 6 Cross-module collaboration · 7 Cross-cutting design · 8 Maven dependencies · 9 Testing architecture · 10 Design decisions · 11 Risks and open points · 12 Build order · 13 Services and controllers as built.

---

## 1. Principles

| # | Principle | Consequence |
|---|---|---|
| 1 | **Contract first.** `openapi.yaml` is the single source of truth. | Controllers implement generated interfaces. Request and response DTOs are generated, never hand-written. |
| 2 | **Modular monolith.** One deployable, strict internal boundaries. | One Maven module per bounded context. Modules are extractable into services later. |
| 3 | **Modules never depend on each other.** | They talk through `bookworm-contracts` (ports and events) only. Maven keeps the build acyclic by construction. |
| 4 | **Schema per context.** | A module owns its PostgreSQL schema. No cross-schema joins and no cross-context foreign keys, matching the DDL. |
| 5 | **Generated DTOs stop at the web layer.** | MapStruct maps DTO to command/query at the edge. Domain and persistence types never appear in the API. |
| 6 | **The database rules stay authoritative.** | Constraints, partial unique indexes, the `version` trigger and the append-only guards remain. The application relies on them and does not duplicate them. |
| 7 | **Side effects across contexts are events**, delivered at least once through the transactional outbox. | Consumers are idempotent. |

---

## 2. Technology baseline

| Concern | Choice | Notes |
|---|---|---|
| Language | Java 21 | Records for commands and events, sealed types for results, virtual threads. |
| Framework | Spring Boot **3.5.x** (pin the last 3.5 release, 3.5.16 at the time of writing) | **Spring Boot 3.5 left OSS support on 30 June 2026.** See risk R-1. |
| Build | Maven 3.9+, multi-module reactor | Enforcer rules: Java 21, dependency convergence, banned inter-module dependencies. |
| Database | PostgreSQL 16 | The DDL needs 14+. Extensions `citext`, `btree_gist`, `pg_trgm`. |
| Persistence | Spring Data JPA / Hibernate 6 | `ddl-auto=validate`. Flyway owns the schema. |
| Migrations | Flyway (`flyway-core` plus `flyway-database-postgresql`) | The validated `db/*.sql` become the baseline. |
| Security | Spring Security 6, OAuth2 Resource Server (JWT, Nimbus) | Tokens are issued by the identity module with `JwtEncoder`. Guest and webhook credentials use custom filters. |
| API generation | OpenAPI Generator Maven plugin 7.x, `spring` generator | Interface-only, Boot 3, Jakarta, bean validation. 3.1 support is partial, so see R-2. |
| Mapping | MapStruct 1.6.x | `componentModel=spring`. Used at the web edge and for read projections. |
| Boilerplate | Lombok | Restricted policy, see decision D-15. |
| Tests | JUnit 5, Testcontainers (PostgreSQL 16), ArchUnit, Awaitility | Real database in every persistence test. |

---

## 3. Module structure

### 3.1 Maven reactor

```text
bookworm/                          parent POM (packaging pom); imports the Spring Boot BOM
├── bookworm-api-spec/             openapi.yaml → generated Spring interfaces + models
├── bookworm-common/               shared kernel, pure Java (no Spring)
├── bookworm-contracts/            cross-context ports, integration events, shared value types
├── bookworm-db/                   Flyway migrations only (resources, no Java)
├── bookworm-platform/             Spring infrastructure: security, errors, idempotency, outbox, auditing
│
├── bookworm-identity/             Authentication, members, guest sessions, roles, addresses
├── bookworm-store/                stores, policies, sales catalogs (internal, no public API)
├── bookworm-catalog/              authors, publishers, categories, books, editions, prices, search, reference data
├── bookworm-engagement/           wishlist, author follow
├── bookworm-cart/                 guest and member carts
├── bookworm-promotion/            coupons, gift points (internal, no public API in v1.0)
├── bookworm-ordering/             checkout sessions, orders, returns
├── bookworm-payment/              payments, refunds, wallet, gateway webhooks
├── bookworm-fulfilment/           shipping rates, shipments, return pickups, digital entitlements, carrier webhooks
├── bookworm-review/               reviews, moderation, rating summary
│
└── bookworm-app/                  Spring Boot main class, configuration, packaging, end-to-end tests
```

16 modules: 5 foundation, 10 domain, 1 application.

**Not built in v1.0:** `recommendation` and `notification` have schemas but no module. The `recommendation` endpoints and the Users, Coupons and gift-point administration endpoints are not in the approved spec. Domain events are still emitted, so a notification or recommendation module can be added later without touching the producers. Their JPA entities are already generated under `bookworm-recommendation/` and `bookworm-notification/`, but those directories are not in the reactor yet.

### 3.2 What each foundation module owns

| Module | Contents | Must not contain |
|---|---|---|
| `bookworm-api-spec` | `openapi.yaml`, generator config, optional template overrides. Output: `*Api` interfaces (one per tag) and request/response models. | Hand-written logic. |
| `bookworm-common` | `Money`, `ErrorCode` catalogue, `DomainException` family, `PageQuery` and `SortSpec` value types, `CallerPrincipal` (plain record: kind, member id, roles, store scope), `DomainEventPublisher` interface, `AuditedEntity` mapped superclass (JPA API only), `Clock` abstraction, id and time helpers. | Spring beans, Spring Security or web types. |
| `bookworm-contracts` | Port interfaces, port DTOs, integration event records, enums shared across contexts (for example `OrderStatus` as seen by others). | Implementations, entities, anything with behaviour beyond records and interfaces. |
| `bookworm-db` | Flyway scripts for all schemas, in one linear history. | Java code. |
| `bookworm-platform` | Auto-configuration for: resource-server and guest and webhook filter chains, global exception handler, `If-Match` and `Idempotency-Key` handling, correlation id, JPA auditing, outbox relay, pagination and sort translation helpers, Jackson strictness. | Business rules. |

### 3.3 Domain module to API tag mapping

| Module | Tags (generated interfaces) | Operations |
|---|---|---|
| identity | Authentication | A1–A9 |
| catalog | Authors, Publishers, Categories, Books, Search | AU1–9, PB1–6, CT1–6, BK1–18, SR1–3 |
| engagement | Wishlist | WL1–5 (author follow AU7–9 is served by catalog's controller and backed by engagement's `AuthorFollowPort`, see 6.3) |
| cart | Cart | CR1–8 |
| ordering | Checkout, Orders, Returns | CK1–10, OR1–5, RT1–7 |
| payment | Payments, Refunds, Wallet | PY1–10, WA1–3 |
| fulfilment | Shipping Rates, Shipments, Return Shipments, Digital Entitlements, Carriers, Shipping Zones, Rate Cards | SH1–34 |
| review | Reviews, Review Moderation | RV1–12 |
| store, promotion | none | internal ports only |

### 3.4 Module and schema ownership

| Module | Owns schema | Reads (through ports only) |
|---|---|---|
| identity | `identity` | `ref` (postal areas, languages) via catalog port |
| store | `store` | none |
| catalog | `catalog`, `ref` | wishlist flag, follow flag, rating summary, delivery estimate (ports) |
| engagement | `engagement` | catalog (book visibility), cart (move to cart) |
| cart | `cart` | catalog (edition, price, availability), store policy |
| promotion | `promotion` | catalog (category tree), ordering (usage) |
| ordering | `ordering` | cart, catalog, promotion, fulfilment (rates), identity (addresses), store policy |
| payment | `payment` | ordering (amount due, owner), store policy |
| fulfilment | `fulfilment` | ordering (lines, address), catalog (weight, fulfilment type), `ref.postal_area` |
| review | `review` (incl. `mv_book_rating_summary`) | ordering (verified purchase), catalog (book visible) |
| platform (infra) | `platform.audit_log`, new `platform.idempotency_record` | none |

Each context schema already contains its own `outbox_event` and `processed_message` tables, so the outbox and inbox need no new tables. They are deliberately **not mapped as JPA entities**: `bookworm-platform` cannot depend on domain modules, so it reads and writes all 12 outbox and inbox table pairs with `JdbcTemplate` (including `FOR UPDATE SKIP LOCKED` polling). Foreign keys from other schemas into `ref` are mapped as plain UUID columns, because the `ref` entities belong to the catalog module. Only catalog maps them as associations. `jsonb` columns use Hibernate's JSON mapping, so Jackson must be on the runtime classpath (the app module already has it through `spring-boot-starter-web`).

### 3.5 Dependency rule

```mermaid
flowchart TB
    app[bookworm-app] --> platform[bookworm-platform]
    app --> domain
    subgraph domain[Domain modules]
        identity & store & catalog & engagement & cart & promotion & ordering & payment & fulfilment & review
    end
    domain --> contracts[bookworm-contracts]
    domain --> common[bookworm-common]
    domain --> apispec[bookworm-api-spec]
    contracts --> common
    platform --> common
    platform --> apispec
    app --> db[bookworm-db]
```

- A domain module depends on `common`, `contracts` and `api-spec` only. The reactor therefore cannot contain a cycle, and ArchUnit proves no domain module imports another's packages.
- Only `bookworm-app` knows all modules. It wires ports to their implementations through normal Spring component scanning of the module configuration classes.

---

## 4. Package structure

### 4.1 Repository layout

```text
bookworm/
├── pom.xml
├── docs/                              api-design.md, architecture.md
├── bookworm-api-spec/
│   └── src/main/resources/openapi/openapi.yaml        (moved here from the repo root; the root file becomes a pointer or symlink)
│       src/main/templates/                             (optional Mustache overrides, see D-6)
├── bookworm-db/
│   └── src/main/resources/db/migration/V1__… V7__…
├── bookworm-app/
│   └── src/main/resources/application.yml, application-local.yml, application-test.yml, application-prod.yml
└── bookworm-<context>/
    └── src/{main,test}/java/com/bookworm/<context>/…
```

### 4.2 Package convention for every domain module (`com.bookworm.<context>`)

```text
com.bookworm.<context>
├── web              implements the generated *Api interfaces; thin
│   ├── controller   one class per generated interface; maps in, delegates, maps out, sets status and headers
│   └── mapper       MapStruct mappers: generated DTO ⇄ command/query/result
├── application      use cases
│   ├── command      immutable command records
│   ├── query        query records and result projections
│   ├── service      @Service classes, one @Transactional boundary per use case
│   ├── policy       authorization and ownership rules (for example OrderAccessPolicy)
│   └── listener     integration-event handlers (inbox-idempotent)
├── domain           business model; no web or security types
│   ├── model        aggregates, entities, value objects, enums, state machines
│   ├── event        domain events (published to the outbox through a platform interface)
│   ├── service      domain services (pricing, rate lookup, eligibility)
│   └── repository   Spring Data repositories (BaseRepository / AppendOnlyRepository), search ports and criteria records
├── infrastructure   technical adapters
│   ├── persistence  specifications and search-port adapters (@Component), projections, native queries
│   ├── port         implementations of contracts ports owned by this module
│   ├── client       adapters that call contracts ports owned by other modules
│   └── scheduling   scheduled jobs (expiry, cleanup)
└── config           @Configuration, @ConfigurationProperties, module registration
```

Rules inside a module:

| From | May use | Must not use |
|---|---|---|
| `web` | `application`, generated API types, `common` | `domain` types directly (they are mapped to or from commands; the one exception is `web.mapper`, see 4.5), `infrastructure` |
| `application` | `domain`, `contracts`, `common` | `web`, generated API types |
| `domain` | `common`, JPA, Spring Data `Repository` | `web`, `application`, `infrastructure`, Spring MVC, Spring Security |
| `infrastructure` | `domain`, `application` (to implement ports), `contracts` | `web` |

### 4.3 Worked example: `bookworm-ordering`

```text
com.bookworm.ordering
├── web
│   ├── controller   CheckoutController (CheckoutApi), OrdersController (OrdersApi), ReturnsController (ReturnsApi)
│   └── mapper       CheckoutWebMapper, OrderWebMapper, ReturnWebMapper
├── application
│   ├── command      PlaceOrderCommand, ModifyOrderCommand, CancelOrderCommand, CreateReturnCommand, …
│   ├── query        OrderSearchQuery, OrderView, CheckoutView, …
│   ├── service      CheckoutService, OrderService, OrderQueryService, ReturnService
│   ├── policy       OrderAccessPolicy (owner, SUPPORT; non-owner means 404)
│   └── listener     PaymentEventsListener (PaymentCaptured, PaymentFailed), ShipmentEventsListener, ReturnEventsListener
├── domain
│   ├── model        Order, OrderLine, OrderStatus (+ transition table), CheckoutSession, ReturnRequest, PricingBreakdown, …
│   ├── event        OrderPlaced, OrderConfirmed, OrderCancelled, …
│   ├── service      PricingCalculator, OrderStateMachine
│   └── repository   OrderRepository, CheckoutSessionRepository, ReturnRequestRepository, ReturnReasonRepository
├── infrastructure
│   ├── persistence  OrderSpecifications, OrderSummaryProjection
│   ├── port         OrderQueryPortImpl, PurchaseVerificationPortImpl   (implements contracts ports)
│   ├── client       CartCheckoutClient, ShippingQuoteClient, CouponClient, … (call other modules' ports)
│   └── scheduling   CheckoutExpiryJob
└── config           OrderingConfig, OrderingProperties
```

### 4.4 Generated code packages

```text
com.bookworm.api            AuthenticationApi, CatalogApi-style per tag: AuthorsApi, BooksApi, CartApi, CheckoutApi, …
com.bookworm.api.model      Money, ErrorResponse, PageMetadata, PageOfBookSummary, CreateReviewRequest, …
```

Generated interfaces live in `target/generated-sources` and are never committed. The request/response models and the mappers are the exception, see 4.5.

### 4.5 Request/response models and mappers (as built)

**Models.** `com.bookworm.api.model` holds 171 types generated from `openapi.yaml` by script and committed to `bookworm-api-spec`: 57 request records, 99 response records, 14 enums and the open `WebhookPayload` map. Regenerate when the spec changes; do not edit by hand. Six string schemas (`Slug`, `Password`, `Phone`, `Pincode`, `HttpsUrl`, `CurrencyCode`) are inlined as `String` with their constraints.

| Concern | Rule |
|---|---|
| Required | `required` and not nullable gives `@NotNull`. Nullable or optional components carry no `@NotNull` and the Javadoc says "May be null". |
| Constraints | `@Size`, `@Pattern`, `@Min/@Max`, `@DecimalMin/@DecimalMax`, `@Email`. Nested records and list elements get `@Valid`; request list elements also get `@NotNull`. JSON Schema patterns match anywhere in the value, so unanchored patterns are wrapped (`(?s).*p.*`) before they reach `@Pattern`. |
| Collections | Response lists, sets and maps are never `null`: empty and unmodifiable. Request collections keep `null` (absent is different from empty); a non-null one is copied and unmodifiable. |
| Defaults | A schema default is applied in the compact constructor when the request value is absent. |
| Secrets | Components named `password`, `token` or `secret`, and `writeOnly` ones, are masked in `toString`; `writeOnly` ones are never serialised. |
| Unknown fields | Requests with `additionalProperties: false` are rejected only when the application sets `spring.jackson.deserialization.fail-on-unknown-properties=true`. `@JsonIgnoreProperties(ignoreUnknown = false)` does not enforce this, so it is not emitted. |
| Money | `Money` and `PositiveMoney` carry a two-decimal string and an ISO code. |

**Mappers.** `bookworm-<ctx>/.../web/mapper/<Entity>Mapper` are MapStruct interfaces configured by `ApiMapperConfig` (`unmappedTargetPolicy = ERROR`, constructor injection, null checks always on, a null bean maps to `null`, a null collection to an empty one). No command or view types exist yet, so the mappers convert entity to DTO and request DTO to entity directly. They are the only classes in `web` allowed to import `domain.model`; the ArchUnit rule excludes `..web.mapper..`. When commands and views are introduced, only the source type changes.

- Response side: `toX`, `toXList` and, for the 15 `PageOf*` envelopes, `toPageOfX(Page<E>)` (page index is zero-based on both sides).
- Money is built from the entity's `BigDecimal` and `currencyId`; the mapper takes a `@Context CurrencyCodes` (id to ISO code) that the caller caches per request.
- Enums whose constants differ get an explicit `@ValueMapping`. `CartStatus.CHECKING_OUT` maps to `LOCKED` and `MERGED` to `ABANDONED`.
- Components that need other aggregates or computation (totals, counts, flags, cross-module ids) are `ignore = true` and listed in the mapper's Javadoc. The application service fills them.
- Request side (admin CRUD and reviews only): `toEntity` and `update(@MappingTarget)` use `ignoreByDefault = true`, trim strings (blank becomes `null`) and never write ids, version, audit columns or associations. `update` replaces (a null clears the column) for PUT, and ignores nulls when the schema is a partial update (`minProperties`). Action requests (login, pay, place order, cancel and so on) have no mapper; they belong to application commands.


---

## 5. Layered architecture

```mermaid
flowchart LR
    client([Client]) --> sec[Security filter chains]
    sec --> corr[Correlation / idempotency / If-Match]
    corr --> web[Web layer\ngenerated *Api impl + MapStruct]
    web --> app[Application layer\nuse cases, @Transactional, policies]
    app --> dom[Domain layer\naggregates, state machines, domain services]
    app --> ports[Contracts ports\nother contexts]
    dom --> repo[Spring Data repositories]
    repo --> pg[(PostgreSQL schema per context)]
    app --> outbox[Outbox writer]
    outbox --> pg
    relay[Outbox relay] --> pg
    relay --> listeners[Application listeners\nin other modules via contracts events]
```

| Layer | Responsibility | Transaction | Key rules |
|---|---|---|---|
| **Security and edge** (platform) | Authenticate (JWT, guest token, webhook signature). Correlation id. Rate limit hook. Strict JSON parsing. | none | Resolves identity into one `CallerPrincipal` type used everywhere. |
| **Web** | Implement the generated interface. Read headers (`If-Match`, `Idempotency-Key`, `X-Store-Id`). Translate sort and page. Set 200/201/204, `ETag`, `Location`. | none | No business rule. No repository access. No entity in a response. |
| **Application** | One method per use case. Load aggregate, check policy, call domain behaviour, save, append outbox events. Orchestrate ports of other contexts. | One `@Transactional` per use case. Read-only for queries. | Owns ownership checks (404 for non-owners), version checks and idempotency scope. |
| **Domain** | Invariants, state transitions, calculations, domain events. | none (participates) | Pure behaviour on aggregates. Throws `DomainException(ErrorCode, meta)`. |
| **Infrastructure** | Query specifications, projections, port implementations, schedulers. | joins caller's transaction | Never leaks Spring Data types upward beyond `Page`/`Pageable` translation. |

**Request path (example: place order, CK9).** Filter chain authenticates the JWT → `IdempotencyFilter` claims the key → `CheckoutController.placeOrder` maps the DTO to `PlaceOrderCommand` → `CheckoutService.placeOrder` (one transaction): load the session and check the owner, ask `CartCheckoutPort` for the snapshot and lock, ask `CouponPort` and `GiftPointsPort` to reserve, build the `Order` aggregate, save it, append `OrderPlaced` to the outbox → controller maps to `OrderResponse`, sets `Location` and `ETag` → the idempotency record stores the response.

**Read path (example: browse books, BK1).** Controller translates `sort` through a whitelist → `BookQueryService` runs a Specification or native query returning projections → MapStruct produces `PageOfBookSummary`. A delivery estimate (`pincode`) and the wishlist flag are added through ports in one batched call, not per row.

---

## 6. Cross-module collaboration

### 6.1 Ports (synchronous, in-process, read or command)

| Port (in `contracts`) | Implemented by | Used by | Purpose |
|---|---|---|---|
| `ReferenceDataPort` | catalog | identity, fulfilment, ordering, payment | Languages, currencies, postal areas. Cached. |
| `CatalogQueryPort` | catalog | cart, engagement, ordering, fulfilment, review, promotion | Edition snapshot (price, availability, weight, fulfilment type), book visibility, category descendants. |
| `StorePolicyPort` | store | cart, ordering, payment, fulfilment | Quantity limits, return window, COD allowed, auto-shipment, default store. |
| `MemberAddressPort` | identity | ordering, fulfilment | Own-address lookup and serviceability input. |
| `GuestCartMergePort` | cart | identity | Merge guest cart on login and register. |
| `CartCheckoutPort` | cart | ordering | Snapshot active cart, lock, unlock, mark converted. |
| `WishlistQueryPort`, `AuthorFollowPort` | engagement | catalog | `wishlisted` and `followedByMe` flags, follow operations AU7–9. |
| `RatingQueryPort` | review | catalog | Rating summary for book cards. |
| `DeliveryEstimatePort` | fulfilment | catalog | Delivery estimate on book cards. |
| `ShippingQuotePort` | fulfilment | ordering | Serviceability and rate options for checkout. |
| `CouponPort`, `GiftPointsPort` | promotion | ordering | Validate, reserve, release, redeem. |
| `OrderQueryPort` | ordering | payment, fulfilment | Amount due, owner, payable state, lines to ship, address snapshot. |
| `PurchaseVerificationPort` | ordering | review | Verified-purchase check. |

Ports are small, return immutable records, and take the `CallerPrincipal` or an explicit member id. A port never returns an entity.

### 6.2 Integration events (asynchronous, at least once)

| Event | Produced by | Consumed by | Effect |
|---|---|---|---|
| `OrderPlaced` | ordering | payment (prepare), promotion, notification (future) | Reservation tracking. |
| `OrderCancelled` | ordering | payment, fulfilment, promotion, cart | Start refund, cancel unshipped shipments, release coupon and points, unlock cart. |
| `OrderModified` | ordering | payment | Cancel open payment (lines changed). |
| `PaymentCaptured` | payment | ordering | Order `CONFIRMED`. |
| `PaymentFailed` | payment | ordering | Order `PAYMENT_FAILED`. |
| `OrderConfirmed` | ordering | fulfilment, promotion | Grant digital entitlements, optional auto-shipment, redeem coupon and points. |
| `ShipmentHandedOver`, `ShipmentDelivered` | fulfilment | ordering | Order `SHIPPED`, `DELIVERED`. |
| `ReturnApproved` | ordering | fulfilment | Schedule return pickup. |
| `ReturnShipmentReceived` | fulfilment | ordering | Return `RECEIVED`. |
| `ReturnCompleted` | ordering | payment | Create refund. |
| `RefundCompleted` | payment | ordering | Order `REFUNDED`. |
| `ReviewDecided` | review | catalog (rating cache), notification (future) | Refresh rating, evict caches. |
| `BookChanged` | catalog | search cache, engagement | Evict caches. |

The event record types live in `bookworm-contracts`. The producer writes the event to its own schema's `outbox_event` in the same transaction as the state change. Consumers record `(message_id, consumer_name)` in `processed_message` before acting, so a replay is a no-op.

### 6.3 Where a tag spans two modules

A generated interface is one per tag, so a single class must implement it. The `Authors` tag mixes catalog operations (AU1–6) with follow operations (AU7–9, which touch the `engagement` schema).

- Decision: the **catalog** module's `AuthorsController` implements the whole `AuthorsApi`. It calls `AuthorFollowPort` (implemented by engagement) for AU7–9 and for `followedByMe`.
- The same pattern applies to `GET /users/me/followed-authors` (AU9).

---

## 7. Cross-cutting design

### 7.1 Security

| Concern | Design |
|---|---|
| Member authentication | `spring-boot-starter-oauth2-resource-server`. `JwtDecoder` verifies signature, `iss`, `aud`, `exp`. Keys are configured per environment with a `kid` for rotation. |
| Token issuing | The identity module signs access JWTs with `JwtEncoder` (asymmetric key). Claims: `sub` (member id), `roles`, `entitlements`, `sid` (session id), `jti`. |
| Refresh token | Opaque random value. Only a hash is stored in `identity.auth_session`. Rotated on every use, with reuse detection that revokes the session family. |
| Guest authentication | Opaque `X-Guest-Token` resolved by a filter against `identity.guest_session` (hash lookup, expiry check). Produces a guest `CallerPrincipal`. |
| Webhooks | Separate `SecurityFilterChain` for `/payments/webhooks/**` and `/shipping/webhooks/**`. Verifies HMAC over the raw body with per-provider secrets. Stores the raw payload before processing. |
| Passwords | `DelegatingPasswordEncoder` with BCrypt. The 72-character limit in the spec matches BCrypt's 72-byte input limit. |
| Authorization | Method security. Roles from the spec's `x-roles` become `@PreAuthorize` on the generated interface (see D-6). Ownership checks are in `application.policy`, and a non-owner receives 404. |
| Filter chains | Order: webhook chain, then API chain (stateless, CSRF disabled, no sessions, CORS from configuration). The public paths come from the spec's empty `security` operations. |
| Principal | One `CallerPrincipal` type (`MEMBER`, `GUEST`, `SYSTEM`) with member id, roles and store scope, available through an argument resolver. |
| Rate limiting | A hook in the edge layer. The mechanism is chosen later (gateway, or Bucket4j). The contract requires 429 with `Retry-After`. |
| Secrets | Environment variables or a secret manager. Nothing in `application.yml`. |

### 7.2 Error handling

- `ErrorCode` (in `common`) is the single catalogue: `code`, HTTP status, default message key. Every domain code in the spec maps one to one (roughly 135; the exact count is fixed when the catalogue is built, because the lint tally also counted shared codes).
- `DomainException` carries an `ErrorCode` and an optional `meta` map.
- One `@RestControllerAdvice` in `platform` converts: `DomainException`, bean validation, unreadable JSON and unknown properties (400), missing `If-Match` or `Idempotency-Key` (428), `OptimisticLockingFailureException` (version conflict), access denied (403), authentication failure (401), unsupported media type (415), and everything else (500) into the `ErrorResponse` envelope with `correlationId`.
- Messages are resolved through `MessageSource` using `Accept-Language`.
- A build-time test compares the `ErrorCode` catalogue with the codes in `openapi.yaml`, so code and contract cannot drift.

### 7.3 Validation (four layers, in order)

1. **Generated Bean Validation** on the models: lengths, patterns, ranges, `required`.
2. **Custom validators** for what the generator cannot express (see 10, D-7): cross-field rules, `oneOf`-required, conditional requirements, `minProperties`, `const`.
3. **Domain invariants** in aggregates (state transitions, quantity limits, ownership).
4. **Database constraints** (unique partial indexes, checks, exclusion constraints) as the last line, mapped to the same error codes by a constraint-name translator.

Jackson is set to fail on unknown properties, which makes the spec's `additionalProperties: false` real. Spring Boot disables this by default.

### 7.4 Optimistic locking and `If-Match`

- Every mutable entity maps `version` (bigint) with `@Version`. The database trigger `platform.fn_audit_on_update()` also sets `version = old + 1`. Both produce the same value for a normal update. A test must prove this (see R-5).
- The controller reads `If-Match`, parses the quoted version and passes `expectedVersion` into the command. The application service compares it with the loaded aggregate before changing anything. `@Version` is the safety net against a concurrent writer.
- Responses return `ETag: "<version>"`.

### 7.5 Idempotency

- `platform.idempotency_record` (new migration): key, operation, caller, request hash, state (`IN_PROGRESS`, `COMPLETED`), response status and body, expiry.
- A filter in `platform` handles `Idempotency-Key` for the operations that declare it (place order, initiate payment, create refund, wallet adjustment): replay returns the stored response, a different body returns 422, a concurrent duplicate returns 409.
- `payment.payment`, `payment.refund` and `payment.wallet_transaction` already hold unique idempotency keys, and these remain the final guard.
- The `ordering` schema has no idempotency column, so the platform table covers place order (see R-6).

### 7.6 Pagination, sorting and filtering

- A `PageRequestFactory` in `platform` builds `PageRequest` from `page`, `size` (default 20, maximum 100) and `sort`.
- Each endpoint declares a `SortSpec` whitelist that maps public names (`price,asc`) to entity or projection properties. Anything else is `VALIDATION_FAILED`.
- A generic mapper builds the generated `PageOf*` objects from `Page<T>`.
- Filters are implemented as JPA Specifications or native queries behind `infrastructure.persistence`. Search uses PostgreSQL full-text (`tsvector`, already indexed in `002_catalog.sql`) with `pg_trgm` for suggestions and typo tolerance.

### 7.7 Persistence conventions

| Topic | Convention |
|---|---|
| Base entity | `BaseEntity` (UUID id from `@UuidGenerator`, id-based `equals`), `AuditedEntity` (`createdAt`, `createdBy`, `updatedAt`, `updatedBy`, `@Version version`, `deleted`) and `AppendOnlyEntity` (`createdAt`, `createdBy`). Append-only entities are also `@Immutable`, matching the DB's update guard. Auditing uses Spring Data JPA's `AuditingEntityListener`: `platform` must provide `@EnableJpaAuditing` and an `AuditorAware<UUID>` that never returns empty (it falls back to the system actor), because `created_by` and `updated_by` are NOT NULL. Soft delete is `@SQLDelete` plus `@SQLRestriction("NOT is_deleted")` on each entity. Entities keep the DB default of each column as a Java initializer. Columns defaulting to `now()` start as `Instant.now()`. |
| Ids | UUID generated in the application (Hibernate `@UuidGenerator`) so ids are known before flush. The database default stays as a fallback. |
| Soft delete | `@SQLDelete` plus `@SQLRestriction("NOT is_deleted")`. Partial unique indexes already scope uniqueness to live rows. |
| Time | `timestamptz` ⇄ `Instant`. A `Clock` bean is injected everywhere, so tests control time. JSON dates use ISO-8601 UTC. |
| Money | `Money` value object (`BigDecimal` scale 2 plus currency). Mapped as embedded columns. JSON uses a string amount. |
| Schemas | Each entity declares `@Table(schema = "<context>")`. Hibernate does not create or alter anything. |
| Fetching | Lazy by default. `open-in-view=false`. Read models use projections to avoid N+1. |
| Auditing | Spring Data auditing sets `createdBy` and `updatedBy` from `CallerPrincipal` (the system actor id for events and jobs). |
| Roles of DB users | Flyway runs as the schema owner. The application runs as a DML-only role. |

### 7.8 Events and the outbox

- `DomainEventPublisher` (interface in `common`, implementation in `platform`) writes to the module's `outbox_event` in the caller's transaction.
- A relay in `platform` polls unpublished rows (`FOR UPDATE SKIP LOCKED`, batch, attempt counter), dispatches each event to in-process listeners, and marks it published. It is safe with several application instances.
- Listeners run in their own transaction and write to `processed_message` first.
- Moving to Kafka later means replacing the relay's sink. Producers and consumers keep the same event types.

### 7.9 Caching

Caffeine through Spring Cache, for reference data (languages, currencies, formats, return reasons), the category tree and store policy. Evicted by `BookChanged` and admin writes. Caching of member-specific data is not allowed.

### 7.10 Scheduling

Jobs: checkout-session expiry, guest-session cleanup, entitlement expiry, outbox relay, review rating refresh, idempotency cleanup. The outbox relay is multi-instance safe by design. The others use a distributed lock (ShedLock, see 8) so only one instance runs each job.

### 7.11 Observability and operations

- Actuator (`health`, `info`, `metrics`, `prometheus`) on a separate management port.
- Micrometer metrics per use case and per outbox lag. Structured JSON logging with `correlationId`, `memberId` and `module` in the MDC.
- Health groups: liveness, readiness (database, outbox lag).
- Graceful shutdown. Virtual threads enabled for request handling, with a bounded Hikari pool sized for the database.

### 7.12 Configuration

`application.yml` (shared), `application-local.yml` (Docker Compose PostgreSQL), `application-test.yml` (Testcontainers), `application-prod.yml` (all values from the environment). Typed `@ConfigurationProperties` per module under the `bookworm.<context>.*` prefix. Store-level business limits stay in the `store_policy` table, not in YAML.

---

## 8. Maven dependencies

Versions of Spring-managed libraries come from the Spring Boot BOM and are not repeated. Versions shown for other libraries must be re-checked when the skeleton is generated.

### 8.1 Parent

| Item | Value |
|---|---|
| Parent | `org.springframework.boot:spring-boot-starter-parent:3.5.16` (see R-1) |
| `java.version` / `maven.compiler.release` | 21 |
| Properties | `mapstruct.version` 1.6.x, `openapi-generator.version` 7.x (7.28.0 was current on Maven Central when this was written; pin after the spike in R-2), `lombok-mapstruct-binding.version` 0.2.0 |
| `dependencyManagement` | All internal modules, MapStruct, ArchUnit, ShedLock |

### 8.2 Dependencies by module

| Module | Compile / runtime | Provided / processor | Test |
|---|---|---|---|
| `bookworm-api-spec` | `spring-web`, `jakarta.validation-api`, `jakarta.annotation-api`, `jackson-annotations`, `mapstruct` (annotations only), `spring-context` (all `provided`, the consumers bring them) | none | none |
| `bookworm-common` | `jakarta.persistence-api`, `hibernate-core`, `spring-data-jpa`, `jakarta.validation-api` (all `provided`, the consumers bring them) | `lombok` | `junit-jupiter`, `assertj` |
| `bookworm-contracts` | `bookworm-common` | none | none |
| `bookworm-db` | `flyway-core`, `flyway-database-postgresql` | none | Testcontainers migration test (in app) |
| `bookworm-platform` | `spring-boot-starter-web`, `-security`, `-oauth2-resource-server`, `-validation`, `-data-jpa`, `-aop`, `-actuator`, `-cache`, `caffeine`, `bookworm-common`, `shedlock-spring` + a JDBC provider (optional, see 7.10) | `lombok` | `spring-boot-starter-test`, `spring-security-test`, `testcontainers` |
| every domain module | `spring-boot-starter-web`, `-data-jpa`, `-validation`, `-security` (method security annotations), `bookworm-common`, `bookworm-contracts`, `bookworm-api-spec`, `mapstruct` | `lombok`, `mapstruct-processor`, `lombok-mapstruct-binding` | `spring-boot-starter-test`, `spring-security-test`, `spring-boot-testcontainers`, `testcontainers:junit-jupiter`, `testcontainers:postgresql`, `archunit-junit5`, `awaitility` |
| `bookworm-identity` (extra) | `spring-security-oauth2-jose` (`JwtEncoder`), `spring-security-crypto` | none | none |
| `bookworm-catalog` (extra) | `spring-boot-starter-cache`, `caffeine` | none | none |
| `bookworm-app` | all domain modules, `bookworm-platform`, `bookworm-db`, `postgresql` (runtime), `spring-boot-starter-actuator`, `micrometer-registry-prometheus` (runtime), optionally the `org.webjars:swagger-ui` webjar to serve the static spec | none | `spring-boot-starter-test`, Testcontainers, `rest-assured` or MockMvc, a contract validator (R-3) |

### 8.3 Build plugins

| Plugin | Module | Configuration (decisions, not code) |
|---|---|---|
| `openapi-generator-maven-plugin` | api-spec | `generatorName=spring`, `library=spring-boot`, `interfaceOnly=true`, `useSpringBoot3=true`, `useTags=true`, `skipDefaultInterface=true`, `useBeanValidation=true`, `performBeanValidation=false`, `useResponseEntity=true`, `openApiNullable=false`, `documentationProvider=none`, `annotationLibrary=none`, `hideGenerationTimestamp=true`, `apiPackage=com.bookworm.api`, `modelPackage=com.bookworm.api.model`, normalizer `SIMPLIFY_ONEOF_ANYOF=true`, type mapping `date-time → java.time.Instant` |
| `maven-compiler-plugin` | all | `release=21`, `annotationProcessorPaths` in this order: Lombok, `lombok-mapstruct-binding`, MapStruct processor. `-parameters`. |
| `maven-enforcer-plugin` | parent | Java 21, Maven 3.9+, `dependencyConvergence`, `bannedDependencies` that forbid `bookworm-<domain>` artifacts as dependencies of another domain module. |
| `maven-surefire-plugin` | all | Unit and slice tests (`*Test`). |
| `maven-failsafe-plugin` | modules with DB tests, app | Integration tests (`*IT`), Testcontainers. |
| `jacoco-maven-plugin` | parent | Coverage gate per module, generated code excluded. |
| `spring-boot-maven-plugin` | app only | Executable jar, layered jar, optional OCI image build. |
| `maven-resources-plugin` | api-spec | Copies the spec as a classpath resource for the optional Swagger UI. |
| Spectral CI step | pipeline | Lint `openapi.yaml` before generation (the §9 governance rules). |

---

## 9. Testing architecture

| Level | Scope | Tools | Database |
|---|---|---|---|
| Unit | Aggregates, state machines, pricing, validators, mappers | JUnit 5, AssertJ, a fixed `Clock` | none |
| Persistence slice | Entities, specifications, soft delete, version trigger interplay, partial unique indexes | `@DataJpaTest` with `@ServiceConnection` PostgreSQL container, Flyway migrations applied | real PostgreSQL 16 |
| Web slice | Controllers, mapping, status codes, headers, error envelope, security rules | `@WebMvcTest`, `spring-security-test` | none (services mocked) |
| Module integration | One module with its ports stubbed | `@SpringBootTest` per module | real PostgreSQL |
| Cross-module flow | Checkout to payment to shipment to delivery, cancel with refund, return with refund, outbox delivery and replay | `@SpringBootTest` in `bookworm-app`, Awaitility | real PostgreSQL |
| Contract | Implementation conforms to `openapi.yaml`: response shapes, error codes parity, required headers, security per operation | spec-driven validator (see R-3), custom parity tests | real PostgreSQL |
| Architecture | Layer rules, module isolation, no entities in `web`, no Spring MVC in `domain`, naming | ArchUnit | none |
| Migration | The Flyway history applies to an empty database and `ddl-auto=validate` passes | Testcontainers | real PostgreSQL |

One shared PostgreSQL container per test JVM (singleton or reusable) keeps the suite fast. Tests clean data through transactions or truncation, never by recreating the schema.

---

## 10. Design decisions

| ID | Decision | Rationale | Alternatives considered | Consequence |
|---|---|---|---|---|
| D-1 | Modular monolith with one Maven module per bounded context | The 10 contexts already have clean schema ownership. One deployable keeps transactions, operations and cost simple. | Microservices from day one | Extraction later needs only a transport swap behind the ports, because modules already communicate through contracts and events. |
| D-2 | Domain modules depend only on `common`, `contracts`, `api-spec` | Prevents cycles (ordering, payment and fulfilment all react to each other) and keeps modules extractable. | Direct module-to-module dependencies | An extra `contracts` module to maintain. Port changes are visible in code review. |
| D-3 | Spec-first with generated interfaces and models; generated models stay in `web` | The approved spec cannot drift from the code. | Code-first with springdoc | The generator and spec quirks become part of the build (R-2). The models are generated by script and committed (4.5). |
| D-4 | Vertical `web` package per module, implementing that module's tags | Keeps the API with the logic it exposes. Matches how the spec is tagged. | A central web module | Tags that span modules need a port (6.3). |
| D-5 | One generated artifact (`api-spec`) for all modules | One generator run, one place to override templates. | One generator run per module with a tag filter | Every module sees all generated types. ArchUnit restricts each `web` package to its own tags. |
| D-6 | A template override emits `@PreAuthorize` from `x-roles` onto generated interface methods | Authorization cannot drift from the contract. | Hand-written annotations on controllers | A small Mustache override to maintain. If roles later become OAuth2 scopes, only the template changes. |
| D-7 | Custom validators for constraints the generator cannot enforce | The generator does not express `if/then` (refund `returnRequestId`), `oneOf` required (rate quote `pincode` or `addressId`), `minProperties` (modify order, edition update), `const true` (`acceptTerms`), cross-field (`from ≤ to`, `minPrice ≤ maxPrice`, band ordering). | Rely on the domain layer alone | A list of validator classes, checked by a test that scans the spec for these keywords so none is forgotten. |
| D-8 | JPA entities are the domain aggregates (no second persistence model) | Avoids a duplicate model and mapping layer. State machines and invariants live on the aggregate. | Separate pure domain plus persistence entities | The domain package depends on JPA annotations. ArchUnit still forbids web, security and MVC types there. |
| D-9 | MapStruct only at the web edge and for projections | One mapping responsibility, readable mappers, no mapping of aggregates to aggregates. | MapStruct everywhere | Mappers are tested for completeness (`unmappedTargetPolicy = ERROR`). Until commands and views exist, mappers convert entity to DTO directly (4.5). |
| D-10 | Transactional outbox and inbox using the existing per-schema tables, in-process relay | Reliable cross-context effects without a broker. The schema was designed for it. | `@TransactionalEventListener` only, or Kafka now | At-least-once delivery means every consumer must be idempotent. A broker can be added later behind the relay. |
| D-11 | Platform idempotency table for key-based replay, plus the existing unique keys in `payment` | Place order has no idempotency column today. One mechanism serves every declared operation. | Per-module idempotency columns | One new migration. Records need expiry cleanup. |
| D-12 | JWT access tokens (asymmetric), opaque rotating refresh tokens, opaque guest tokens | Short-lived stateless access with revocable sessions. Matches the three security schemes in the spec. | Sessions, or opaque access tokens | The refresh and guest stores are hit on each refresh or guest request. Key rotation needs `kid` handling. |
| D-13 | Central `ErrorCode` catalogue plus a spec-parity test | The domain error codes (about 135) are part of the contract. | Codes as scattered strings | Every new code is added in one place and checked against the spec. |
| D-14 | Hibernate `@Version` and the database trigger both advance `version`; the service also checks `If-Match` explicitly | A clean 412/409 before any work, with a safety net for races. | Hibernate check only | Needs a test proving no double increment (R-5). |
| D-15 | Lombok policy: allowed `@Getter`, `@RequiredArgsConstructor`, `@Slf4j`, `@Builder` on commands, and on entities `@Setter`, a public `@NoArgsConstructor` (so application services in other packages can create entities) and `@Setter(AccessLevel.NONE)` on collections. Forbidden: `@Data`, `@ToString` and `@EqualsAndHashCode` on entities. Records for commands, events, views. | Keeps entity equality and lazy loading safe. | Lombok everywhere, or none | A short rule set enforced by ArchUnit and code review. |
| D-16 | PostgreSQL full-text search with `pg_trgm`, no external search engine in v1 | The `tsvector` index and trigram extension already exist. The scale does not justify another system. | Elasticsearch or OpenSearch | `SEARCH_UNAVAILABLE` stays defined for a future engine. |
| D-17 | Flyway with one linear history in `bookworm-db`, starting from the validated `db/*.sql` | Deterministic ordering across schemas that share seed data and extensions. | Per-module migration folders | Script names carry the schema (`V8__ordering_add_x.sql`) and CODEOWNERS enforces ownership. |
| D-18 | Two database roles: migration owner and DML-only application role | Least privilege. A compromised app cannot alter schema. | One role | Environment setup needs two credentials. |
| D-19 | Virtual threads on, bounded connection pool | Simple blocking code with high concurrency. | Reactive stack | Avoid long `synchronized` blocks and unbounded external calls. Pool size is the real concurrency limit. |
| D-20 | A `store` module with no controllers, and a `promotion` module with no public API in v1.0 | Checkout, cart and shipping rules need store policy and coupons even though their admin APIs are outside the spec. | Hard-code policy, or stub coupons | Both modules expose ports now and can add controllers later without moving code. |
| D-21 | Reference data (`ref` schema) owned by catalog and exposed through `ReferenceDataPort`, cached | Catalog already serves the reference endpoints. | A separate reference module | Slightly broader catalog module. Other modules never query `ref` directly. |
| D-22 | `X-Store-Id` resolved in the edge layer into the principal's store scope, then checked by policy | A client-supplied tenant selector must be authorized, not trusted. | Trust the header | Store-admin operations need a membership check per request. |

---

## 11. Risks and open points

| ID | Risk or open point | Impact | Mitigation |
|---|---|---|---|
| R-1 | **Spring Boot 3.5 is out of OSS support** (ended 30 June 2026; the last OSS release was 3.5.16). 4.0 and later lines are supported. | Security fixes need a commercial subscription. | Build on 3.5.x as requested, keep to Boot-managed APIs and avoid deprecated ones, and schedule a Boot 4 migration as the first post-v1 task. Confirm the decision with the stakeholder. |
| R-2 | OpenAPI Generator support for OpenAPI 3.1 is partial. The spec uses `type: [x, "null"]`, `oneOf` with null, `const`, `if/then`, numeric `exclusiveMinimum` and `allOf` pages. | Wrong or awkward models, or build failure. | First task is a spike: generate from the current spec and review the models. Use the `SIMPLIFY_ONEOF_ANYOF` normalizer. Fallback: a build step that down-converts 3.1 to 3.0 before generation, with the 3.1 file kept as the master. |
| R-3 | Contract-test tooling for 3.1 is limited. | Weaker conformance checking. | Evaluate spec-driven validators first. Fallback: custom tests that load `openapi.yaml` and assert shapes, status codes, security and error-code parity. |
| R-4 | The governance review proposed contract changes (412 for stale `If-Match`, 429 everywhere, scopes, `meta` on errors, webhook timestamps, flattened wishlist page). | Code generated now would change later. | Decide the P0 items before generating the skeleton. The architecture does not depend on them: the `ErrorCode` catalogue, security configuration and error advice are central. |
| R-5 | DB trigger and Hibernate `@Version` both set `version`. | A double increment would cause false conflicts. | Persistence tests assert the exact version after update and after soft delete. |
| R-6 | `ordering` has no idempotency column for place order. | A retried POST could create two orders. | Platform idempotency table (D-11), plus a unique constraint idea on the checkout session id in `customer_order` (candidate migration). |
| R-7 | Tags spanning modules (Authors) and the same generated artifact used by all modules. | Accidental cross-module use of generated types. | ArchUnit rules, and the port-based pattern in 6.3. |
| R-8 | The existing `db/001_users.sql` wraps work in `BEGIN`/`COMMIT` and seeds data. | Conflicts with Flyway's own transaction. | Remove the explicit transaction statements when importing. Validate the whole history in the migration test. |
| R-9 | No stock quantity exists (schema gap 6). | Overselling cannot be prevented. | Out of scope. `CHECKOUT_STOCK_UNAVAILABLE` stays status-based. |
| R-10 | A `webhookSignature` scheme is only a placeholder name (`X-Signature`). | Provider integration may need other headers. | Keep verification behind a `WebhookVerifier` strategy per provider. |

---

## 12. Suggested build order (for the next stage)

1. Parent POM, enforcer rules, `bookworm-api-spec` with the generator spike (R-2).
2. `bookworm-common`, `bookworm-contracts`, `bookworm-db` (migrations applied by a Testcontainers test).
3. `bookworm-platform` (security chains, error advice, correlation, idempotency, outbox relay) and `bookworm-app` skeleton.
4. `identity`, `store`, `catalog` (the read path first: browse, search, reference data).
5. `cart`, `engagement`.
6. `promotion`, `ordering` (checkout, then orders, then returns).
7. `payment`, `fulfilment`.
8. `review`.
9. Contract, architecture and cross-module flow tests, then hardening (rate limiting, observability, performance).

---

## 13. Services and controllers as built

Sections 1 to 12 are the design. This section records where the code differs from it and what the build requires. Verified by 76 tests in an integration harness (PostgreSQL 16.4, MockMvc): 48 persistence, mapper and DTO tests, plus `OpenApiParityTest`, `ErrorEnvelopeTest`, `AuthFlowTest`, `CatalogApiTest`, `OrderFlowTest` and `ReviewApiTest`.

### 13.1 Deviations from sections 1 to 12

| Design says | As built | Why |
|---|---|---|
| Controllers implement generated `*Api` interfaces (D-3, D-6) | 24 standalone `@RestController` classes under `bookworm-<module>/.../web/controller`, annotated with springdoc/Swagger annotations | No generator is wired in. `OpenApiParityTest` compares `/v3/api-docs` with `openapi.yaml` (145 operations: operationId, tag, parameters, response codes, body kind, security names, servers, schemes, tags). |
| 23 tags, 23 controllers | 24 controllers. Author follow (AU7 to AU9) lives in `engagement` as `AuthorFollowController`, because `AuthorFollowService` is there | Modules must not depend on each other (6.3) |
| Application services use commands and views, not API types | Services take request DTOs and return response DTOs. `application` also imports `web.mapper`, and `contracts` depends on `api-spec` | One mapping layer instead of two. A known breach of principle 5. |
| `@PreAuthorize` from `x-roles` (D-6) | Staff-only roles are checked in the controller with `caller.requireAnyRole(...)`. Services check ownership and role-dependent behaviour only | Roles come from the spec's `roles` and access text. Example of role-dependent behaviour: SUPPORT sees all orders, payments and returns, and `CATALOG_MANAGER` sees books that are not `PUBLISHED`. |
| Outbox and inbox (D-10) | Events go through `SpringDomainEventPublisher` (in-process listeners) | Outbox not built. |
| Platform idempotency table (D-11) | `Idempotency-Key` is honoured by `PaymentService.initiate` and `RefundService.create` only (unique keys in `payment`). It is accepted and validated, but not stored, for place order (CK9) and wallet adjustment (WA3) | See 13.9. |
| `notification` and `recommendation` modules | Entities and repositories only. There is no `MemberNotifier` implementation beyond a logging default | No service layer was requested. |

### 13.2 Controllers

- Every controller is `@RestController @RequestMapping("/api/v1") @Validated @RequiredArgsConstructor` with a springdoc `@Tag`. Each method carries `@Operation`, `@Parameter`, `@ApiResponses` (every response in the spec) and the request-body annotations.
- Bean validation comes from the spec: `@Valid @RequestBody`, and `@Min`, `@Max`, `@Size`, `@Pattern`, `@DecimalMin` and `@DateTimeFormat` on query, path and header parameters.
- Status codes follow the spec. `201` responses build a `Location` from the created id. Versioned resources return an `ETag` from `version`. Two locations are not in the spec: guest session `/auth/guest-sessions/{guestSessionId}` (A1) and registration `/users/me` (A2).
- `If-Match` is parsed by `ETags.parseIfMatch` and passed to the service as `expectedVersion`, which calls `Versions.check`. A missing required `If-Match` returns 428 before any role check; a malformed one returns 400; a stale one returns 409.
- Webhooks (`PY7`, `SH14`) take the raw `String` body and an `X-Signature` header. `WebhookBodies.toMap` parses the body with a non-strict mapper after the signature is verified.
- Controllers may import their own module's domain enums, only to convert query-filter enums (`valueOf(api.name())`). Reviews, entitlements and wallet transactions use this. `BookQueries` and `OrderQueries` build query objects.
- Controller Javadoc lists the operations in spec order.

### 13.3 Platform web classes (`com.bookworm.platform.web`)

| Class | Role |
|---|---|
| `Caller`, `CallerArgumentResolver` | `@Caller(Mode)` injects a `CallerPrincipal`. Modes: `MEMBER`, `MEMBER_OR_GUEST`, `OPTIONAL`. The mode is derived from the operation's security. Public operations that read the caller use `OPTIONAL`. |
| `ETags` | Parses and formats `If-Match` and `ETag`. |
| `Paging` | Turns `page` and `size` into a `Pageable`. Sorting goes through `SortParser` with a per-endpoint whitelist. |
| `CorrelationIdFilter` | Reads or creates `X-Correlation-Id`, puts it in the log context and echoes it. |
| `WebConfig` | Registers the argument resolver. |
| `ApiExceptionHandler` | The error envelope `{timestamp, status, code, message, path, correlationId, details[]}`. Covers validation, malformed JSON, unknown properties, 415, 401, 403, 404, 409, 428, and `DomainException`. |
| `DateRanges`, `WebhookBodies` | Shared parsing for `from`/`to` filters and webhook bodies. |
| `OpenApiConfig` | Info, two servers, three security schemes, 23 tags. An `OpenApiCustomizer` strips the `/api/v1` prefix, so paths and server URLs match `openapi.yaml`. |

`CallerResolverPort` (in `bookworm-contracts`) is implemented by identity's `infrastructure/port/CallerResolverPortImpl`. It reads the bearer JWT or `X-Guest-Token` and the optional `X-Store-Id`.

### 13.4 Access rules in code

- Staff-only operations fail with 403 in the controller. A member on an owner-or-staff operation (orders, payments, shipments of the member's own order, returns, refunds, reviews) gets the own records, and 404 for anyone else's.
- `SUPPORT` reads all orders, payments, returns and refunds. `STORE_ADMIN` manages shipments, return receipt, rate cards. `PLATFORM_ADMIN` manages carriers and zones. `MODERATOR` moderates reviews. `CATALOG_MANAGER` writes the catalogue.
- API role strings: `CUSTOMER`, `STORE_ADMIN`, `CATALOG_MANAGER`, `SUPPORT`, `MODERATOR`, `PLATFORM_ADMIN`.
- Role checks use the roles in the access token until it expires. A role change takes effect at the next refresh.
- `X-Store-Id` is resolved but has no membership check yet (D-22 is open).

### 13.5 Ports, events and contract changes made while building

- `PromotionPorts.CouponPort.reserve` returns a redemption id, and `codeOfRedemption` was added.
- `FulfilmentPorts.ShippingQuotePort` returns an empty list when nothing matches, and carries `methodCode`.
- `PaymentViewPort` gained the read methods that ordering needs. `Events.PaymentInitiated` and `Events.OrderCancelled` gained fields.
- `OrderingPorts.ReturnLineView(returnLineId, orderLineId, quantity)` and `orderIdsOfLines` were added for returns and refunds.
- `If-Match` (`expectedVersion`) was added to 13 service methods that the spec marks as versioned.
- Refund and payment reads: allowed for the payer, or for `SUPPORT`; otherwise 404.

### 13.6 Business rules fixed by the build

- Prices are tax-inclusive, so tax is 0 on every line.
- Payments use a simulated gateway. The confirmation signature is HMAC-SHA256 hex of `gatewayOrderRef|gatewayPaymentRef`. The `SIM` gateway row is created on the first payment initiation, so a webhook for any other code returns 404 `PAYMENT_GATEWAY_NOT_FOUND`.
- Error statuses: `AUTH_WEAK_PASSWORD` 422, `AUTH_EMAIL_NOT_VERIFIED` 403, `AUTH_TOKEN_INVALID` and `AUTH_TOKEN_EXPIRED` 401, `AUTH_TOKEN_ALREADY_USED` 409, `PAYMENT_SIGNATURE_INVALID` 422, `PAYMENT_WEBHOOK_SIGNATURE_INVALID` 401.
- Login and guest-session merge need an active store; without one the result is a 500 "No active store is configured". Migration V6 creates one (section 14.3).
- `store_policy.return_window_days` must be set when `return_allowed` is true.
- Carrier webhook: body `{trackingNumber, statusCode, occurredAt, location, description}`, `X-Signature` = HMAC-SHA256 hex of the raw body with `bookworm.fulfilment.carrier-webhook-secret`. `DELIVERED` moves the shipment and the order to `DELIVERED`.
- Digital downloads: signed links (`bookworm.fulfilment.download-secret`). A revoked entitlement returns 409 `ENTITLEMENT_NOT_ACTIVE`. The tracking URL is the carrier's `trackingUrlTemplate` with `{trackingNumber}` replaced.
- The wishlist sorts by `addedAt,desc` (default) or `addedAt,asc`. Price filters apply to the store's default currency only.
- The moderation log schema knows only the decisions `APPROVED` and `REJECTED`, so a removal (RV11) is logged as `REJECTED` with its reason. A review edited by its owner goes back to moderation.
- Fixed in the services during controller testing: `AuthorService`, `PublisherService`, `BookService` and `CategoryService` `update` now compute the slug and name checks before `mapper.update`. Before, a PUT without a slug, or with a clashing slug, flushed a half-updated entity and returned 500. `WishlistService.add` now returns the id of the persisted item.

### 13.7 Configuration

| Property | Used by |
|---|---|
| `bookworm.auth.jwt-secret` (at least 32 bytes), `bookworm.auth.log-tokens` (test only) | `AuthProperties`: token signing. With `log-tokens` the default notifier logs verification and reset tokens. |
| `bookworm.payment.gateway-secret` | `PaymentProperties`: simulated gateway and payment webhook signature |
| `bookworm.fulfilment.carrier-webhook-secret`, `bookworm.fulfilment.download-secret` | `FulfilmentProperties`: carrier webhook and download links |
| `spring.jackson.deserialization.fail-on-unknown-properties=true` | Unknown JSON properties return 400 |
| `spring.jpa.open-in-view=false`, `spring.jpa.hibernate.ddl-auto=validate` | Schema is owned by `db/*.sql` |

Secrets must come from the environment in production. The values in the test harness are not secrets.

### 13.8 Required dependencies

The module poms now exist (section 14.5). The table lists what the code needs:

| Dependency | Version | Used by |
|---|---|---|
| `spring-boot-starter-web`, `spring-boot-starter-validation`, `spring-boot-starter-json`, `spring-boot-starter-data-jpa` | Boot 3.5.x | platform, all modules |
| `springdoc-openapi-starter-webmvc-api` | 2.8.9 | `OpenApiConfig`, controllers |
| `postgresql` | managed | persistence |
| `lombok`, `mapstruct` and `mapstruct-processor` | MapStruct 1.6.3 | all modules |
| `spring-security-crypto` | managed | password hashing |
| `nimbus-jose-jwt` | 9.47 | access tokens |
| Java | 21 | all |

### 13.9 Known gaps

- `Idempotency-Key` is not stored for place order and wallet adjustment. A replayed place order returns 409 `CHECKOUT_INVALID_STATE`.
- `GET /books` `pincode` (BK2) and `GET /search/books` `minRating` (SR1) are accepted and ignored. Language and format filters take one value. Facets are computed from a sample of 500 books. The rating materialized view is not used.
- No automatic shipment creation, no expiry jobs (checkout, payment, pickup), and return pickups are scheduled by hand.
- No race protection for concurrent cart, payment or shipment creation. Rate-card period overlap is not enforced.
- `OrderService.modify` keeps discounts and shipping fixed. Gift points are not returned for an order cancelled after confirmation.
- No notification module. Messages are not localised.
- For `OPTIONAL` security, springdoc emits `bearerAuth` and `guestToken` as separate requirements; the spec also lists `{}`.

## 14. Security, errors, migrations, tests and deployment as built

Stage 13. It supersedes the security notes of 7.1 and 7.2 and the gap list of 13.9 where they differ.

### 14.1 Security (Spring Security, JWT, RBAC)

Classes are in `com.bookworm.platform.security`, except `JwtProvider` (identity module).

| Class | Role |
|---|---|
| `SecurityConfig` | Stateless filter chain: CSRF, form login, HTTP basic and logout disabled (bearer tokens, no cookies). A throwing `AuthenticationManager` bean stops Boot from creating a default user. |
| `JwtFilter` | Reads `Authorization: Bearer <jwt>` or, for guests, `X-Guest-Token`. Puts a `CallerAuthentication` in the security context. It never answers a request itself. A rejected token is stored in the request attribute `JwtFilter.FAILURE_ATTRIBUTE`. |
| `JwtProvider` (identity) | Issues and verifies HS256 access tokens: `sub` = member id, `roles` claim, `iss`, `exp`. Rejects another algorithm (including `alg=none`), a bad signature, another issuer, a missing or past `exp`. A secret under 32 bytes stops the start-up. |
| `AuthorizationRules` | The URL rules below. First match wins. |
| `AppRoles`, `CallerAuthentication` | Map a caller onto the authorities. |
| `ApiAuthenticationEntryPoint`, `ApiAccessDeniedHandler` | 401 and 403 as problem documents. |
| `SecurityAuditorAware` | `created_by` and `updated_by`: the member id, or the system actor for guests and background work. |

**Roles.** The requested roles are mapped onto the roles the API already has:

| Role | Who holds it | Authorities |
|---|---|---|
| `GUEST` | A caller with a valid guest token | `ROLE_GUEST` |
| `CUSTOMER` | Every signed-in member, staff included | `ROLE_CUSTOMER` |
| `ADMIN` | A member with any of `STORE_ADMIN`, `CATALOG_MANAGER`, `SUPPORT`, `MODERATOR`, `PLATFORM_ADMIN` | `ROLE_ADMIN`, plus `ROLE_<code>` for each staff role |

**URL rules (coarse gate).** The controllers still check which staff role an operation needs and who owns the record (13.4).

| Rule | Access |
|---|---|
| `/actuator/health/**`, `/v3/api-docs/**`, `/swagger-ui/**` | public |
| `POST /auth/**` except logout, payment and shipping webhooks (signature checked by the services) | public |
| `POST /auth/logout`, `POST /cart/merge`, `POST /books/*/reviews`, author follow and unfollow | `CUSTOMER` |
| `GET` on authors, publishers, categories, books, reference data, search, return reasons, shipping methods and estimates, a review | public |
| `/cart/**`, `POST /shipping/rate-quotes` | `GUEST` or `CUSTOMER` |
| Writes on the catalogue, `GET /books/*/editions/*/prices`, carriers, shipping zones, rate cards, moderation, refunds, wallet adjustments, shipments, return approval and shipments, entitlement revocation, review moderation | `ADMIN` |
| Everything else | `CUSTOMER` |

**Answers.** No token on a protected URL: 401. A guest on a member-only URL: 401, not 403, because a guest is not signed in. A signed-in member without the role: 403. Every 401 carries `WWW-Authenticate: Bearer`.

**Stale tokens.** A bad or expired token leaves the request anonymous. Public operations that ignore the caller still work, because a client may send a stale token to `/auth/token/refresh`. Operations that personalise the answer (`@Caller(OPTIONAL)`, for example `GET /authors`) answer 401 with the reason.

**Authentication APIs.** Register, login, refresh, logout, e-mail verification, password reset and guest sessions already existed in `AuthenticationController`. They were wired into the rules, not rewritten.

### 14.2 Error handling (RFC 9457)

Every failure is `application/problem+json`. The body keeps the earlier envelope, so existing clients still work.

| Member | Content |
|---|---|
| `type` | `urn:problem-type:bookworm:<code-in-kebab-case>` |
| `title`, `status`, `detail`, `instance` | Standard members. `instance` is the request path. |
| `code`, `message`, `path` | The stable `ErrorCode`, and copies of `detail` and `instance` |
| `timestamp`, `correlationId`, `details[]` | `details[]` holds `{field, code, message}` per broken field |

`Problems` builds the document. `ApiExceptionHandler` (a `ResponseEntityExceptionHandler`) answers controller failures. `ProblemResponseWriter` answers failures raised in the security filters, where no controller advice runs.

| Failure | Status and code |
|---|---|
| Business rule (`DomainException(ErrorCode)`) | The status of the code |
| Bean validation, constraint violation, bad parameter, unknown JSON property | 400 `VALIDATION_FAILED` with `details[]` |
| Malformed JSON | 400 `MALFORMED_REQUEST` |
| Wrong content type | 415 `UNSUPPORTED_MEDIA_TYPE` |
| Missing `If-Match` / stale version | 428 `PRECONDITION_REQUIRED` / 409 `VERSION_CONFLICT` |
| Database constraint the services did not check first (new) | 409 `DATA_CONFLICT` |
| No or bad credentials / missing role (raised in the filters or by Spring Security) | 401 `UNAUTHENTICATED` / 403 `FORBIDDEN` |
| Anything else | 500 `INTERNAL_ERROR`, with no detail leaked |

**Contract change.** The error media type changed from `application/json` to `application/problem+json`. `openapi.yaml`, the 24 controllers' `@ApiResponse` annotations, the `ErrorResponse` schema and `docs/api-design.md` were updated.

### 14.3 Flyway migrations

`bookworm-app/src/main/resources/db/migration`. Flyway runs at start-up; Hibernate only validates (`ddl-auto: validate`). `db/001..007_*.sql` stay as the source of `V1`.

| File | Content |
|---|---|
| `V1__initial_schema.sql` | Schemas, tables, indexes, views and reference data (the concatenation of `db/001..007`) |
| `V2__seed_categories.sql` | The genres of the storefront sidebar |
| `V3__seed_books.sql` | The nine books of the storefront wireframe, with editions, INR prices and categories |
| `V4__seed_authors.sql` | The authors, and the book links |
| `V5__seed_publishers.sql` | Fictitious publishers (the wireframe shows none), and the publisher of each book |
| `V6__seed_default_store.sql` | Store `BOOKWORM` (INR) and its policy: returns allowed, 30 days |

**Order workaround.** The requested order puts books (V3) before publishers (V5), but `catalog.book.publisher_id` is `NOT NULL`. V3 drops the constraint, V5 sets every publisher and restores it. After V5 the schema is the same as if the order had been different.

**V6 is an addition.** The API prices and ships against the first `ACTIVE` store (by code). Without a store every request that needs a currency, browsing included, fails.

### 14.4 Tests

| Kind | Where | Tools |
|---|---|---|
| Unit (no Spring, no database) | `identity`: `JwtProviderTest`. `platform`: `AppRolesTest`, `JwtFilterTest`, `SecurityAuditorAwareTest`, `CallerArgumentResolverTest`, `ProblemsTest`. `engagement`: `WishlistServiceTest` | JUnit 5, Mockito, AssertJ |
| Controller (`@WebMvcTest`) | `engagement`: `WishlistControllerTest`, with the real security chain, caller resolver and error handler | MockMvc, `@MockitoBean` |
| Repository | `bookworm-app`: `RepositoryTest`, `SearchRepositoryTest`, `EntityBehaviourTest` | PostgreSQL |
| API and workflow (full context) | `bookworm-app`: `AuthFlowTest`, `CatalogApiTest`, `ReviewApiTest`, `OrderFlowTest` (cart, checkout, payment, order workflow), `ShippingAdminApiTest` (carriers, zones, rate cards, quotes), `ErrorEnvelopeTest`, `OpenApiParityTest`, `SchemaValidationTest`, `DtoValidationTest`, `MapperTest` | MockMvc |
| Security (full context) | `bookworm-app`: `SecurityIntegrationTest`: guest, customer and admin across the URL rules; expired, wrong-issuer, wrong-key, tampered and unsigned tokens; 401 and 403 document shape | MockMvc |
| Migrations | `bookworm-app`: `FlywayMigrationTest`: V1 to V6 on an empty database, Hibernate validation, seed data through the API | PostgreSQL |

The integration tests use `@IntegrationTest`. `PostgresInitializer` starts a `postgres:16-alpine` Testcontainer and sets the datasource, so they need Docker. Unit and `@WebMvcTest` tests need nothing.

**Coverage.** JaCoCo `prepare-agent` is in the parent pom, so every module's tests are measured; `bookworm-app` writes the aggregate report (`mvn verify`, `target/site/jacoco-aggregate`). Code that MapStruct generates (`*MapperImpl`) is excluded. There is no build-breaking threshold: `jacoco:check` cannot aggregate across modules.

Measured on the whole code base with the generated mappers excluded: lines 82.8% (5,047 of 6,093), instructions 83.1%, methods 84.3%, branches 54.5%. With the generated mappers included, lines are 66.1%. The target of 80% is met for lines and instructions, not for branches. Weak modules (line coverage): promotion 29%, ecommendation 25%, store 53%, payment 72%, ordering 76%, identity 76%. Coupons, gift points and returns have no API-level test yet.

**Defects the new tests found and fixed.**

- `CarrierService.update`, `ShippingZoneService.update`, `RateCardService.updateCard` and `updateRule` queried after changing the entity. Hibernate flushed the change first, so a clashing code, start date or weight band failed on the database constraint (now 409 `DATA_CONFLICT`) instead of the specific code. The checks now run before the update.
- `GET /shipping/delivery-estimates` without credentials failed with 500 (`NullPointerException` on the missing caller).
- A 401 now carries `WWW-Authenticate`, and `ProblemResponseWriter` no longer appends `;charset=UTF-8` to the media type.

### 14.5 Build layout

The workspace is a Maven reactor: `pom.xml` (parent `spring-boot-starter-parent` 3.5.16, Java 21, annotation processors, JaCoCo), 16 library modules and `bookworm-app`. Module boundaries are enforced by the module poms: a module sees only what it declares.

`bookworm-app` holds `BookwormApplication`, `PersistenceConfig` (entity scan, repositories, JPA auditing), `application.yml`, the migrations, the integration tests and the Spring Boot repackage. Run it with `mvn -pl bookworm-app -am package`.

### 14.6 Deployment

At the workspace root: `Dockerfile`, `docker-compose.yml`, `.dockerignore`, `.env.example`.

- **Dockerfile.** Two stages: `maven:3.9-eclipse-temurin-21` builds `bookworm-app` (tests skipped); `eclipse-temurin:21-jre-alpine` runs it as a non-root user. `HEALTHCHECK` calls `/actuator/health/readiness`.
- **docker-compose.yml.** `postgres:16-alpine` with `pg_isready`, a named volume, and the `app` service that waits for a healthy database (`depends_on: service_healthy`). Flyway migrates before the application serves traffic. Secrets come from `.env`; compose stops if a required one is missing.
- **Health.** `/actuator/health` (public), with `liveness` and `readiness` probes. `show-details: never`.

```
cp .env.example .env      # then replace every value
docker compose up --build
curl http://localhost:8080/actuator/health
```

Not run: Docker is not installed on the build machine, so the image build, the compose stack and the Testcontainers tests were not executed. Flyway, the application and the tests ran against PostgreSQL 16.4 started without Docker.