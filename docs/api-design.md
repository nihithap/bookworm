# Online Bookstore: REST API Design

Design documentation only. No OpenAPI yet. It builds on the requirements, the DDD domain model and the PostgreSQL schema produced earlier.

Contents
1. API conventions
2. Common DTOs and common error codes
3. Authentication
4. Users
5. Authors
6. Publishers
7. Categories
8. Books
9. Search
10. Wishlist
11. Cart
12. Orders
13. Payments
14. Shipping
15. Reviews
16. Coupons and gift points
17. Recommendations
18. Traceability to the domain model

---

## 1. API Conventions

| Topic | Decision |
|---|---|
| Base path | `/api/v1`. All URIs below are relative to it. |
| Style | Resource-oriented REST over HTTPS, JSON (`application/json; charset=utf-8`). Nouns in URIs, plural collections, kebab-case path segments, camelCase JSON fields. |
| IDs | UUID strings. |
| Money | `Money` = `{ "amount": "399.00", "currency": "INR" }`. The amount is a decimal string with 2 decimals. Never a float. |
| Dates | ISO-8601 UTC (`2026-07-21T10:15:30Z`). Date-only fields use `YYYY-MM-DD`. |
| Authentication | `Authorization: Bearer <access token>` (JWT, short-lived). Guests send `X-Guest-Token: <guest session token>`. |
| Access labels | **Public** = no token. **Guest** = guest token or member token. **Member** = member token. **Role** = member with that role (`CATALOG_MANAGER`, `STORE_ADMIN`, `SUPPORT`, `MODERATOR`, `PLATFORM_ADMIN`). |
| Pagination | `page` (0-based, default 0), `size` (default 20, max 100), `sort=field,asc\|desc`. The response is a `Page<T>`. |
| Optimistic locking | Every mutable resource returns `version` in the body and `ETag: "<version>"`. `PUT`, `PATCH` and `DELETE` on it require `If-Match: "<version>"`. Without it the API returns **428**. A stale value returns **409 `VERSION_CONFLICT`**. |
| Idempotency | Operations that create money or order side effects (`POST /orders`, `POST /orders/{id}/payments`, refunds) require `Idempotency-Key: <uuid>`. A replay returns the original result. A different body with the same key returns 422 `IDEMPOTENCY_KEY_REUSED`. |
| Soft delete | `DELETE` is a soft delete (`is_deleted`). It returns 204. A deleted resource is never returned, so a later `GET` returns 404. |
| Command-style actions | State transitions that are not plain updates use `POST /{resource}/{id}/{action}` (for example `/orders/{id}/cancel`). The action name is a verb. |
| Correlation | `X-Correlation-Id` is accepted and always echoed. It is generated if missing. |
| Content negotiation | `Accept-Language` selects the language of error messages. |
| Status codes | 200 OK, 201 Created (with `Location`), 202 Accepted (async), 204 No Content, 400 syntax or field validation, 401, 403, 404, 409 conflict, 422 business-rule violation, 423 locked, 428, 429, 500, 502 (gateway or carrier failure), 503. |
| Rate limiting | `429` with `Retry-After`. Stricter limits on `/auth/*`. |

In the tables below, **\*** after a field name means required. "Req" is the request DTO. "Res" is the response DTO.

---

## 2. Common DTOs and Common Errors

### 2.1 Common DTOs

| DTO | Fields |
|---|---|
| `Money` | `amount` (decimal string), `currency` (ISO 4217, 3 letters) |
| `Page<T>` | `content[]`, `page`, `size`, `totalElements`, `totalPages` |
| `AddressRequest` | `label`, `recipientName`*, `phone`*, `line1`*, `line2`, `pincode`* |
| `AddressResponse` | `id`, `label`, `recipientName`, `phone`, `line1`, `line2`, `pincode`, `city`, `state`, `country`, `isDefault`, `version` |
| `ErrorResponse` | RFC 9457 Problem Details, `application/problem+json`: `type`, `title`, `status`, `detail`, `instance`, plus the extensions `code`, `timestamp`, `correlationId`, `details[]` (each `{ field, code, message }`). `message` and `path` repeat `detail` and `instance`. |
| `AuditInfo` (included in admin responses) | `createdAt`, `createdBy`, `updatedAt`, `updatedBy`, `version` |

### 2.2 Common validation rules (apply everywhere unless overridden)

| Rule | Description |
|---|---|
| String fields | Trimmed. Not blank when required. Maximum length is the DB column length. No control characters. |
| UUID fields | Must be valid UUIDs. |
| Pagination | `size` between 1 and 100. `page` ≥ 0. `sort` must be one of the allowed fields of that endpoint. |
| Unknown JSON fields | Rejected with `VALIDATION_FAILED`. |
| Money | `amount` ≥ 0, scale ≤ 2. `currency` must exist in `ref.currency`. |
| Phone | E.164 (`^\+[1-9][0-9]{7,14}$`). |
| Pincode | 6 digits (`^[0-9]{6}$`) and must exist in `ref.postal_area`. |

### 2.3 Common error codes (any endpoint)

| HTTP | Code | When |
|---|---|---|
| 400 | `VALIDATION_FAILED` | A field or parameter is invalid. `details[]` lists each field. |
| 400 | `MALFORMED_REQUEST` | Body is not valid JSON, or content type is wrong. |
| 401 | `UNAUTHENTICATED` | Missing, invalid or expired token. |
| 403 | `FORBIDDEN` | Authenticated but not allowed (role, ownership or entitlement). |
| 404 | `RESOURCE_NOT_FOUND` | The resource does not exist, is soft-deleted, or is not visible to the caller. |
| 409 | `VERSION_CONFLICT` | `If-Match` version is stale (optimistic lock). |
| 415 | `UNSUPPORTED_MEDIA_TYPE` | Content type not JSON. |
| 422 | `IDEMPOTENCY_KEY_REUSED` | Same `Idempotency-Key` with a different body. |
| 428 | `PRECONDITION_REQUIRED` | `If-Match` or `Idempotency-Key` missing where required. |
| 429 | `RATE_LIMITED` | Too many requests. |
| 500 | `INTERNAL_ERROR` | Unexpected server failure. |
| 503 | `SERVICE_UNAVAILABLE` | Dependency down or maintenance. |

Domain tables below list only the **additional** codes for that domain. Each endpoint's "Errors" column lists the domain codes plus the relevant common ones (the common ones are abbreviated: VF = `VALIDATION_FAILED`, UA = `UNAUTHENTICATED`, FB = `FORBIDDEN`, NF = `RESOURCE_NOT_FOUND`, VC = `VERSION_CONFLICT`, PR = `PRECONDITION_REQUIRED`).

---

## 3. Authentication

Domain: Identity and Access (`/auth`). Tables: `identity.member`, `member_credential`, `auth_session`, `guest_session`, `member_token`.

### 3.1 Endpoints

| # | Resource | Method | URI | Access | Req | Res | Success | Errors |
|---|---|---|---|---|---|---|---|---|
| A1 | Guest session | POST | `/auth/guest-sessions` | Public | none (optional `GuestSessionRequest`) | `GuestSessionResponse` | 201 | `RATE_LIMITED` |
| A2 | Registration | POST | `/auth/register` | Public / Guest | `RegisterRequest` | `RegisterResponse` | 201 | VF, `AUTH_EMAIL_ALREADY_REGISTERED`, `AUTH_PHONE_ALREADY_REGISTERED`, `AUTH_WEAK_PASSWORD` |
| A3 | Email verification | POST | `/auth/email-verifications` | Public | `VerifyEmailRequest` | none | 204 | VF, `AUTH_TOKEN_INVALID`, `AUTH_TOKEN_EXPIRED`, `AUTH_TOKEN_ALREADY_USED` |
| A4 | Email verification (resend) | POST | `/auth/email-verifications/resend` | Public | `ResendVerificationRequest` | none | 202 | VF, `RATE_LIMITED` |
| A5 | Login session | POST | `/auth/login` | Public / Guest | `LoginRequest` | `TokenResponse` | 200 | VF, `AUTH_INVALID_CREDENTIALS`, `AUTH_ACCOUNT_LOCKED`, `AUTH_ACCOUNT_SUSPENDED`, `AUTH_ACCOUNT_DEACTIVATED`, `AUTH_EMAIL_NOT_VERIFIED` |
| A6 | Token refresh | POST | `/auth/token/refresh` | Public | `RefreshRequest` | `TokenResponse` | 200 | VF, `AUTH_REFRESH_TOKEN_INVALID`, `AUTH_REFRESH_TOKEN_EXPIRED`, `AUTH_REFRESH_TOKEN_REVOKED` |
| A7 | Logout | POST | `/auth/logout` | Member | `LogoutRequest` | none | 204 | VF, UA |
| A8 | Password reset (request) | POST | `/auth/password-resets` | Public | `PasswordResetRequest` | none (always 202, to avoid account enumeration) | 202 | VF, `RATE_LIMITED` |
| A9 | Password reset (confirm) | POST | `/auth/password-resets/confirm` | Public | `PasswordResetConfirmRequest` | none | 204 | VF, `AUTH_TOKEN_INVALID`, `AUTH_TOKEN_EXPIRED`, `AUTH_TOKEN_ALREADY_USED`, `AUTH_WEAK_PASSWORD` |

Behaviour notes:
- **A5** can send `guestSessionId`. The server then runs `MergeGuestCart` and marks the guest session `CONVERTED`.
- **A5** increments `failed_attempts`. After 5 failures the account is locked for 15 minutes (`AUTH_ACCOUNT_LOCKED`, HTTP 423).
- **A7** revokes the refresh token (`auth_session.revoked_at`). The access token remains valid until it expires.
- **A8** always returns 202, whether or not the email exists.

### 3.2 Request DTOs and validation

| DTO | Field | Type | Req | Validation |
|---|---|---|---|---|
| `GuestSessionRequest` | `userAgent` | string | N | ≤ 255 |
| `RegisterRequest` | `email` | string | Y | Valid email, ≤ 254, stored lower-case. Must be unique among active members. |
| | `password` | string | Y | 10–72 chars, at least 1 upper, 1 lower, 1 digit, 1 symbol. Must not contain the email local part. |
| | `firstName` | string | Y | 1–80, letters, spaces, `'`, `-`, `.` |
| | `lastName` | string | N | ≤ 80, same charset |
| | `phone` | string | N | E.164. Unique among active members. |
| | `preferredLanguage` | string | N | Must exist in `ref.language` (for example `en`). |
| | `guestSessionId` | uuid | N | Must be an ACTIVE, unexpired guest session. |
| | `acceptTerms` | boolean | Y | Must be `true`. |
| `VerifyEmailRequest` | `token` | string | Y | 1–128 chars. Must match a non-expired, unused `EMAIL_VERIFY` token. |
| `ResendVerificationRequest` | `email` | string | Y | Valid email. |
| `LoginRequest` | `email` | string | Y | Valid email. |
| | `password` | string | Y | 1–72 chars. |
| | `guestSessionId` | uuid | N | Valid guest session, if provided. |
| `RefreshRequest` | `refreshToken` | string | Y | 1–512 chars. |
| `LogoutRequest` | `refreshToken` | string | Y | Must belong to the caller. |
| `PasswordResetRequest` | `email` | string | Y | Valid email. |
| `PasswordResetConfirmRequest` | `token` | string | Y | Valid unused `PASSWORD_RESET` token. |
| | `newPassword` | string | Y | Same policy as `password` above. Must differ from the last password. |

### 3.3 Response DTOs

| DTO | Fields |
|---|---|
| `GuestSessionResponse` | `guestSessionId`, `guestToken`, `expiresAt` |
| `RegisterResponse` | `memberId`, `email`, `status` (`REGISTERED`), `emailVerificationRequired` |
| `TokenResponse` | `accessToken`, `tokenType` (`Bearer`), `expiresIn` (seconds), `refreshToken`, `refreshExpiresAt`, `member` (`MemberSummary`: `id`, `firstName`, `lastName`, `email`, `roles[]`, `entitlements[]`), `cartMerged` (boolean) |

### 3.4 Authentication error codes

| HTTP | Code | Meaning |
|---|---|---|
| 401 | `AUTH_INVALID_CREDENTIALS` | Email or password is wrong (the same message for both). |
| 401 | `AUTH_TOKEN_INVALID` | Verification or reset token is unknown. |
| 401 | `AUTH_TOKEN_EXPIRED` | Verification or reset token has expired. |
| 401 | `AUTH_REFRESH_TOKEN_INVALID` / `AUTH_REFRESH_TOKEN_EXPIRED` / `AUTH_REFRESH_TOKEN_REVOKED` | Refresh token problems. |
| 403 | `AUTH_ACCOUNT_SUSPENDED` | Member status is `SUSPENDED`. |
| 403 | `AUTH_ACCOUNT_DEACTIVATED` | Member status is `DEACTIVATED`. |
| 403 | `AUTH_EMAIL_NOT_VERIFIED` | Login blocked until email is verified. |
| 409 | `AUTH_EMAIL_ALREADY_REGISTERED` | Active member with the same email exists. |
| 409 | `AUTH_PHONE_ALREADY_REGISTERED` | Active member with the same phone exists. |
| 409 | `AUTH_TOKEN_ALREADY_USED` | The one-time token was already used. |
| 422 | `AUTH_WEAK_PASSWORD` | Password policy not met (`details[]` lists the failed rules). |
| 423 | `AUTH_ACCOUNT_LOCKED` | Too many failed logins. The body includes `lockedUntil`. |

---

## 4. Users

Domain: Identity and Access (`/users`, `/roles`, `/entitlements`, `/postal-areas`). Tables: `identity.member`, `address`, `role`, `entitlement`, `member_role`, `member_entitlement`, `ref.postal_area`.

### 4.1 Endpoints: current member (self-service)

| # | Resource | Method | URI | Access | Req | Res | Success | Errors |
|---|---|---|---|---|---|---|---|---|
| U1 | Profile | GET | `/users/me` | Member | none | `MemberResponse` | 200 | UA |
| U2 | Profile | PATCH | `/users/me` | Member | `UpdateProfileRequest` | `MemberResponse` | 200 | VF, UA, VC, PR, `USER_PHONE_ALREADY_IN_USE` |
| U3 | Password | PUT | `/users/me/password` | Member | `ChangePasswordRequest` | none | 204 | VF, UA, `USER_CURRENT_PASSWORD_INCORRECT`, `AUTH_WEAK_PASSWORD` |
| U4 | Account deactivation | POST | `/users/me/deactivation` | Member | `DeactivateAccountRequest` | none | 204 | VF, UA, `USER_CURRENT_PASSWORD_INCORRECT`, `USER_HAS_OPEN_ORDERS` |
| U5 | Addresses | GET | `/users/me/addresses` | Member | none | `AddressResponse[]` | 200 | UA |
| U6 | Address | POST | `/users/me/addresses` | Member | `AddressRequest` | `AddressResponse` | 201 | VF, UA, `USER_ADDRESS_LIMIT_REACHED`, `USER_PINCODE_NOT_SERVICEABLE` |
| U7 | Address | GET | `/users/me/addresses/{addressId}` | Member | none | `AddressResponse` | 200 | UA, NF |
| U8 | Address | PUT | `/users/me/addresses/{addressId}` | Member | `AddressRequest` | `AddressResponse` | 200 | VF, UA, NF, VC, PR, `USER_PINCODE_NOT_SERVICEABLE` |
| U9 | Address | DELETE | `/users/me/addresses/{addressId}` | Member | none | none | 204 | UA, NF, VC, PR, `USER_DEFAULT_ADDRESS_CANNOT_BE_DELETED` |
| U10 | Default address | PUT | `/users/me/addresses/{addressId}/default` | Member | none | `AddressResponse` | 200 | UA, NF |
| U11 | Postal area lookup | GET | `/postal-areas?pincode=` | Public | query: `pincode` | `PostalAreaResponse` | 200 | VF, NF |

### 4.2 Endpoints: administration

| # | Resource | Method | URI | Access | Req | Res | Success | Errors |
|---|---|---|---|---|---|---|---|---|
| U12 | Users | GET | `/users` | `PLATFORM_ADMIN`, `SUPPORT` | query: `q`, `status`, `role`, `page`, `size`, `sort` | `Page<MemberAdminResponse>` | 200 | VF, UA, FB |
| U13 | User | GET | `/users/{userId}` | `PLATFORM_ADMIN`, `SUPPORT` | none | `MemberAdminResponse` | 200 | UA, FB, NF |
| U14 | User status | PUT | `/users/{userId}/status` | `PLATFORM_ADMIN` | `ChangeUserStatusRequest` | `MemberAdminResponse` | 200 | VF, UA, FB, NF, VC, PR, `USER_INVALID_STATUS_TRANSITION` |
| U15 | Roles | GET | `/roles` | `PLATFORM_ADMIN` | none | `RoleResponse[]` | 200 | UA, FB |
| U16 | User roles | POST | `/users/{userId}/roles` | `PLATFORM_ADMIN` | `AssignRoleRequest` | `MemberAdminResponse` | 201 | VF, UA, FB, NF, `USER_ROLE_ALREADY_ASSIGNED` |
| U17 | User role | DELETE | `/users/{userId}/roles/{roleId}` | `PLATFORM_ADMIN` | query: `storeId` (optional) | none | 204 | UA, FB, NF, `USER_LAST_ADMIN_CANNOT_BE_REMOVED` |
| U18 | Entitlements | GET | `/entitlements` | `PLATFORM_ADMIN`, `CATALOG_MANAGER` | none | `EntitlementResponse[]` | 200 | UA, FB |
| U19 | User entitlements | POST | `/users/{userId}/entitlements` | `PLATFORM_ADMIN` | `GrantEntitlementRequest` | `MemberAdminResponse` | 201 | VF, UA, FB, NF, `USER_ENTITLEMENT_ALREADY_GRANTED` |
| U20 | User entitlement | DELETE | `/users/{userId}/entitlements/{entitlementId}` | `PLATFORM_ADMIN` | none | none | 204 | UA, FB, NF |

### 4.3 Request DTOs and validation

| DTO | Field | Type | Req | Validation |
|---|---|---|---|---|
| `UpdateProfileRequest` (PATCH, partial) | `firstName` | string | N | 1–80 |
| | `lastName` | string | N | ≤ 80 |
| | `phone` | string | N | E.164, unique among active members |
| | `preferredLanguage` | string | N | Must exist in `ref.language` |
| | At least one field must be present. `email` cannot be changed here. | | | |
| `ChangePasswordRequest` | `currentPassword` | string | Y | Must match the stored hash. |
| | `newPassword` | string | Y | Password policy. Different from `currentPassword`. |
| `DeactivateAccountRequest` | `password` | string | Y | Must match the stored hash. |
| | `reason` | string | N | ≤ 300 |
| `AddressRequest` | see 2.1 | | | `recipientName` 1–120, `line1` 1–200, `line2` ≤ 200, `label` ≤ 40, phone and pincode as in 2.2. Maximum 10 addresses per member. |
| `ChangeUserStatusRequest` | `status` | enum | Y | `ACTIVE`, `SUSPENDED`, `LOCKED`. Allowed moves: `ACTIVE`↔`SUSPENDED`, `LOCKED`→`ACTIVE`. |
| | `reason` | string | Y when `SUSPENDED` | 1–300 |
| `AssignRoleRequest` | `roleId` | uuid | Y | Must exist. |
| | `storeId` | uuid | N | Required for store-scoped roles (`STORE_ADMIN`). Must exist. |
| `GrantEntitlementRequest` | `entitlementId` | uuid | Y | Must exist. |
| | `expiresAt` | datetime | N | Must be in the future. |
| Query `GET /users` | `q` | string | N | 2–100. Matches email, name or phone. |
| | `status` | enum | N | Member status values. |
| | `role` | string | N | Role code. |
| | `sort` | string | N | `createdAt`, `email`, `lastLoginAt`. |

### 4.4 Response DTOs

| DTO | Fields |
|---|---|
| `MemberResponse` | `id`, `email`, `firstName`, `lastName`, `phone`, `preferredLanguage`, `status`, `emailVerified`, `roles[]`, `entitlements[]`, `createdAt`, `version` |
| `MemberAdminResponse` | `MemberResponse` + `lastLoginAt`, `failedAttempts`, `lockedUntil`, `roleAssignments[]` (`roleId`, `roleCode`, `storeId`, `grantedAt`), `entitlementGrants[]` (`entitlementId`, `code`, `grantedAt`, `expiresAt`), `AuditInfo` |
| `RoleResponse` | `id`, `code`, `name`, `description`, `entitlements[]` |
| `EntitlementResponse` | `id`, `code`, `name`, `description` |
| `PostalAreaResponse` | `pincode`, `city`, `state`, `country`, `serviceable` |

### 4.5 Users error codes

| HTTP | Code | Meaning |
|---|---|---|
| 409 | `USER_PHONE_ALREADY_IN_USE` | Phone is held by another active member. |
| 409 | `USER_ROLE_ALREADY_ASSIGNED` | Member already has this role in this scope. |
| 409 | `USER_ENTITLEMENT_ALREADY_GRANTED` | Entitlement already granted. |
| 422 | `USER_CURRENT_PASSWORD_INCORRECT` | Current password does not match. |
| 422 | `USER_HAS_OPEN_ORDERS` | Cannot deactivate while orders are not yet completed. |
| 422 | `USER_ADDRESS_LIMIT_REACHED` | Maximum 10 addresses. |
| 422 | `USER_PINCODE_NOT_SERVICEABLE` | Pincode is not in any shipping zone. |
| 422 | `USER_DEFAULT_ADDRESS_CANNOT_BE_DELETED` | Set another default first (unless it is the only address). |
| 422 | `USER_INVALID_STATUS_TRANSITION` | The status change is not allowed from the current status. |
| 422 | `USER_LAST_ADMIN_CANNOT_BE_REMOVED` | At least one `PLATFORM_ADMIN` must remain. |

---

## 5. Authors

Domain: Catalog (`/authors`) and Engagement (follow). Tables: `catalog.author`, `catalog.book_author`, `engagement.author_follow`. `BookSummary` is defined in section 8.4.

### 5.1 Endpoints

| # | Resource | Method | URI | Access | Req | Res | Success | Errors |
|---|---|---|---|---|---|---|---|---|
| AU1 | Authors | GET | `/authors` | Public | query: `q`, `page`, `size`, `sort` | `Page<AuthorResponse>` | 200 | VF |
| AU2 | Author | GET | `/authors/{authorId}` | Public | none | `AuthorResponse` | 200 | NF |
| AU3 | Author | POST | `/authors` | `CATALOG_MANAGER` | `AuthorRequest` | `AuthorResponse` | 201 | VF, UA, FB, `AUTHOR_SLUG_ALREADY_EXISTS` |
| AU4 | Author | PUT | `/authors/{authorId}` | `CATALOG_MANAGER` | `AuthorRequest` | `AuthorResponse` | 200 | VF, UA, FB, NF, VC, PR, `AUTHOR_SLUG_ALREADY_EXISTS` |
| AU5 | Author | DELETE | `/authors/{authorId}` | `CATALOG_MANAGER` | none | none | 204 | UA, FB, NF, VC, PR, `AUTHOR_HAS_BOOKS` |
| AU6 | Author's books | GET | `/authors/{authorId}/books` | Public | query: `sort`, `page`, `size` | `Page<BookSummary>` | 200 | VF, NF |
| AU7 | Author follow | PUT | `/authors/{authorId}/follow` | Member | none | none (idempotent) | 204 | UA, NF, `AUTHOR_FOLLOW_LIMIT_REACHED` |
| AU8 | Author follow | DELETE | `/authors/{authorId}/follow` | Member | none | none (idempotent) | 204 | UA, NF |
| AU9 | My writers | GET | `/users/me/followed-authors` | Member | query: `page`, `size` | `Page<FollowedAuthorResponse>` | 200 | VF, UA |

### 5.2 Request DTOs and validation

| DTO | Field | Type | Req | Validation |
|---|---|---|---|---|
| `AuthorRequest` | `displayName` | string | Y | 1–200 |
| | `slug` | string | N | 1–220, pattern `^[a-z0-9]+(-[a-z0-9]+)*$`. Generated from `displayName` when absent. Unique among active authors. |
| | `biography` | string | N | ≤ 10000 |
| | `photoUrl` | string | N | `https` URL, ≤ 500 |
| Query `GET /authors` | `q` | string | N | 2–100 (partial, case-insensitive match on name) |
| | `sort` | string | N | `displayName` (default), `createdAt` |

### 5.3 Response DTOs

| DTO | Fields |
|---|---|
| `AuthorResponse` | `id`, `displayName`, `slug`, `biography`, `photoUrl`, `bookCount`, `followerCount`, `followedByMe` (null for guests), `version`, `createdAt`, `updatedAt` |
| `FollowedAuthorResponse` | `author` (`AuthorResponse`), `followedAt`, `latestBooks[]` (up to 3 `BookSummary`) |

### 5.4 Error codes

| HTTP | Code | Meaning |
|---|---|---|
| 409 | `AUTHOR_SLUG_ALREADY_EXISTS` | Another active author uses the slug. |
| 409 | `AUTHOR_HAS_BOOKS` | Author is linked to books. Remove the link first. |
| 422 | `AUTHOR_FOLLOW_LIMIT_REACHED` | A member can follow at most 500 authors. |

---

## 6. Publishers

Domain: Catalog (`/publishers`). Table: `catalog.publisher`.

### 6.1 Endpoints

| # | Resource | Method | URI | Access | Req | Res | Success | Errors |
|---|---|---|---|---|---|---|---|---|
| PB1 | Publishers | GET | `/publishers` | Public | query: `q`, `page`, `size`, `sort` | `Page<PublisherResponse>` | 200 | VF |
| PB2 | Publisher | GET | `/publishers/{publisherId}` | Public | none | `PublisherResponse` | 200 | NF |
| PB3 | Publisher | POST | `/publishers` | `CATALOG_MANAGER` | `PublisherRequest` | `PublisherResponse` | 201 | VF, UA, FB, `PUBLISHER_NAME_ALREADY_EXISTS`, `PUBLISHER_SLUG_ALREADY_EXISTS` |
| PB4 | Publisher | PUT | `/publishers/{publisherId}` | `CATALOG_MANAGER` | `PublisherRequest` | `PublisherResponse` | 200 | VF, UA, FB, NF, VC, PR, `PUBLISHER_NAME_ALREADY_EXISTS`, `PUBLISHER_SLUG_ALREADY_EXISTS` |
| PB5 | Publisher | DELETE | `/publishers/{publisherId}` | `CATALOG_MANAGER` | none | none | 204 | UA, FB, NF, VC, PR, `PUBLISHER_HAS_BOOKS` |
| PB6 | Publisher's books | GET | `/publishers/{publisherId}/books` | Public | query: `sort`, `page`, `size` | `Page<BookSummary>` | 200 | VF, NF |

### 6.2 Request DTOs and validation

| DTO | Field | Type | Req | Validation |
|---|---|---|---|---|
| `PublisherRequest` | `name` | string | Y | 1–200. Unique, case-insensitive, among active publishers. |
| | `slug` | string | N | 1–220, `^[a-z0-9]+(-[a-z0-9]+)*$`. Generated from `name` when absent. Unique. |
| | `websiteUrl` | string | N | `https` URL, ≤ 300 |
| | `contactEmail` | string | N | Valid email, ≤ 254 |
| | `description` | string | N | ≤ 5000 |
| Query `GET /publishers` | `q` | string | N | 2–100 |
| | `sort` | string | N | `name` (default), `createdAt` |

### 6.3 Response DTOs and errors

`PublisherResponse`: `id`, `name`, `slug`, `websiteUrl`, `contactEmail` (admin callers only), `description`, `bookCount`, `version`, `createdAt`, `updatedAt`.

| HTTP | Code | Meaning |
|---|---|---|
| 409 | `PUBLISHER_NAME_ALREADY_EXISTS` | Name already used. |
| 409 | `PUBLISHER_SLUG_ALREADY_EXISTS` | Slug already used. |
| 409 | `PUBLISHER_HAS_BOOKS` | Publisher still has books. |

---

## 7. Categories

Domain: Catalog (`/categories`). Table: `catalog.category` (self-referencing tree, maximum depth 3).

### 7.1 Endpoints

| # | Resource | Method | URI | Access | Req | Res | Success | Errors |
|---|---|---|---|---|---|---|---|---|
| CT1 | Categories | GET | `/categories` | Public | query: `view` (`TREE` default, `FLAT`), `parentId`, `includeCounts` | `CategoryResponse[]` | 200 | VF, NF (unknown `parentId`) |
| CT2 | Category | GET | `/categories/{categoryId}` | Public | none | `CategoryResponse` | 200 | NF |
| CT3 | Category | POST | `/categories` | `CATALOG_MANAGER` | `CategoryRequest` | `CategoryResponse` | 201 | VF, UA, FB, `CATEGORY_SLUG_ALREADY_EXISTS`, `CATEGORY_NAME_ALREADY_EXISTS`, `CATEGORY_MAX_DEPTH_EXCEEDED` |
| CT4 | Category | PUT | `/categories/{categoryId}` | `CATALOG_MANAGER` | `CategoryRequest` | `CategoryResponse` | 200 | VF, UA, FB, NF, VC, PR, `CATEGORY_SLUG_ALREADY_EXISTS`, `CATEGORY_NAME_ALREADY_EXISTS` |
| CT5 | Category move | POST | `/categories/{categoryId}/move` | `CATALOG_MANAGER` | `MoveCategoryRequest` | `CategoryResponse` | 200 | VF, UA, FB, NF, VC, PR, `CATEGORY_CYCLE_DETECTED`, `CATEGORY_MAX_DEPTH_EXCEEDED`, `CATEGORY_NAME_ALREADY_EXISTS` |
| CT6 | Category | DELETE | `/categories/{categoryId}` | `CATALOG_MANAGER` | none | none | 204 | UA, FB, NF, VC, PR, `CATEGORY_NOT_EMPTY` |

Books of a category are listed with `GET /books?categoryId=` (section 8). `view=TREE` returns root nodes with nested `children`. `view=FLAT` returns a flat list ordered by `sortOrder`.

### 7.2 Request DTOs and validation

| DTO | Field | Type | Req | Validation |
|---|---|---|---|---|
| `CategoryRequest` | `name` | string | Y | 1–100. Unique among siblings (case-insensitive). |
| | `slug` | string | N | 1–120, `^[a-z0-9]+(-[a-z0-9]+)*$`. Generated from `name` when absent. Globally unique. |
| | `parentId` | uuid | N | Must exist. Must not be the category itself. Null means root. |
| | `sortOrder` | int | N | 0–9999. Default 0. |
| `MoveCategoryRequest` | `parentId` | uuid | N | Null moves to root. Must not be the category or one of its descendants. |
| | `sortOrder` | int | N | 0–9999 |

### 7.3 Response DTOs and errors

`CategoryResponse`: `id`, `name`, `slug`, `parentId`, `sortOrder`, `bookCount` (when `includeCounts=true`), `children[]` (`CategoryResponse`, only for `TREE`), `version`.

| HTTP | Code | Meaning |
|---|---|---|
| 409 | `CATEGORY_SLUG_ALREADY_EXISTS` | Slug used. |
| 409 | `CATEGORY_NAME_ALREADY_EXISTS` | Sibling with the same name exists. |
| 409 | `CATEGORY_NOT_EMPTY` | Category has child categories or books. |
| 422 | `CATEGORY_CYCLE_DETECTED` | New parent is the category or a descendant. |
| 422 | `CATEGORY_MAX_DEPTH_EXCEEDED` | The tree would become deeper than 3 levels. |

---

## 8. Books

Domain: Catalog (`/books`, `/reference`). Tables: `catalog.book`, `book_author`, `book_category`, `edition`, `edition_price`, `ref.book_format`, `ref.language`, `ref.currency`.

Visibility: Guests and members see only `PUBLISHED` books that belong to a sales catalog they are entitled to. `CATALOG_MANAGER` and `PLATFORM_ADMIN` see all statuses.

### 8.1 Endpoints

| # | Resource | Method | URI | Access | Req | Res | Success | Errors |
|---|---|---|---|---|---|---|---|---|
| BK1 | Books (browse) | GET | `/books` | Public / Guest | query (8.3) | `Page<BookSummary>` | 200 | VF, `BOOK_INVALID_PRICE_RANGE` |
| BK2 | Book | GET | `/books/{bookId}` | Public / Guest | query: `pincode` (optional, for delivery estimate) | `BookDetailResponse` | 200 | VF, NF |
| BK3 | Book | POST | `/books` | `CATALOG_MANAGER` | `BookRequest` | `BookDetailResponse` (status `DRAFT`) | 201 | VF, UA, FB, `BOOK_SLUG_ALREADY_EXISTS`, `BOOK_REFERENCE_NOT_FOUND` |
| BK4 | Book | PUT | `/books/{bookId}` | `CATALOG_MANAGER` | `BookRequest` | `BookDetailResponse` | 200 | VF, UA, FB, NF, VC, PR, `BOOK_SLUG_ALREADY_EXISTS`, `BOOK_REFERENCE_NOT_FOUND` |
| BK5 | Book | DELETE | `/books/{bookId}` | `CATALOG_MANAGER` | none | none | 204 | UA, FB, NF, VC, PR, `BOOK_INVALID_STATE` |
| BK6 | Book publication | POST | `/books/{bookId}/publish` | `CATALOG_MANAGER` | none | `BookDetailResponse` | 200 | UA, FB, NF, VC, PR, `BOOK_INVALID_STATE`, `BOOK_NOT_PUBLISHABLE` |
| BK7 | Book publication | POST | `/books/{bookId}/unpublish` | `CATALOG_MANAGER` | none | `BookDetailResponse` | 200 | UA, FB, NF, VC, PR, `BOOK_INVALID_STATE` |
| BK8 | Book discontinuation | POST | `/books/{bookId}/discontinue` | `CATALOG_MANAGER` | none | `BookDetailResponse` | 200 | UA, FB, NF, VC, PR, `BOOK_INVALID_STATE` |
| BK9 | Editions | GET | `/books/{bookId}/editions` | Public / Guest | none | `EditionResponse[]` | 200 | NF |
| BK10 | Edition | POST | `/books/{bookId}/editions` | `CATALOG_MANAGER` | `EditionCreateRequest` | `EditionResponse` | 201 | VF, UA, FB, NF, `EDITION_ISBN_ALREADY_EXISTS` |
| BK11 | Edition | PUT | `/books/{bookId}/editions/{editionId}` | `CATALOG_MANAGER` | `EditionUpdateRequest` | `EditionResponse` | 200 | VF, UA, FB, NF, VC, PR |
| BK12 | Edition | DELETE | `/books/{bookId}/editions/{editionId}` | `CATALOG_MANAGER` | none | none | 204 | UA, FB, NF, VC, PR, `BOOK_LAST_EDITION_REQUIRED` |
| BK13 | Edition availability | PUT | `/books/{bookId}/editions/{editionId}/availability` | `CATALOG_MANAGER` | `AvailabilityRequest` | `EditionResponse` | 200 | VF, UA, FB, NF, VC, PR |
| BK14 | Edition prices | GET | `/books/{bookId}/editions/{editionId}/prices` | `CATALOG_MANAGER` | query: `currency` | `PriceResponse[]` (history, newest first) | 200 | UA, FB, NF |
| BK15 | Edition price | POST | `/books/{bookId}/editions/{editionId}/prices` | `CATALOG_MANAGER` | `PriceRequest` | `PriceResponse` | 201 | VF, UA, FB, NF, `PRICE_EFFECTIVE_FROM_INVALID`, `PRICE_PERIOD_OVERLAP` |
| BK16 | Languages | GET | `/reference/languages` | Public | none | `LanguageResponse[]` | 200 | none |
| BK17 | Book formats | GET | `/reference/book-formats` | Public | none | `BookFormatResponse[]` | 200 | none |
| BK18 | Currencies | GET | `/reference/currencies` | Public | none | `CurrencyResponse[]` | 200 | none |

Notes:
- **BK15** closes the current price (`valid_to`) and opens the new one in one transaction. The new price never changes existing carts' snapshots or placed orders.
- **BK6** is allowed from `DRAFT` and `UNPUBLISHED`. **BK7** only from `PUBLISHED`. **BK8** from `PUBLISHED` or `UNPUBLISHED`.
- **BK5** is only allowed for `DRAFT` or `UNPUBLISHED` books.

### 8.2 Request DTOs and validation

| DTO | Field | Type | Req | Validation |
|---|---|---|---|---|
| `BookRequest` | `title` | string | Y | 1–300 |
| | `subtitle` | string | N | ≤ 300 |
| | `slug` | string | N | 1–320, `^[a-z0-9]+(-[a-z0-9]+)*$`. Generated from `title` when absent. Unique. |
| | `description` | string | N | ≤ 20000 |
| | `publisherId` | uuid | Y | Must exist. |
| | `authorIds` | uuid[] | Y | 1–10 items, unique. Order is the display order (`author_order`). Each must exist. |
| | `categoryIds` | uuid[] | Y | 1–5 items, unique. Each must exist. |
| | `primaryCategoryId` | uuid | Y | Must be one of `categoryIds`. |
| | `coverImageUrl` | string | N | `https` URL, ≤ 500 |
| `EditionCreateRequest` | `formatCode` | enum | Y | `PAPERBACK`, `HARDCOVER`, `EBOOK` (must exist in `ref.book_format`). Not changeable later. |
| | `languageCode` | string | Y | Must exist in `ref.language`. |
| | `isbn13` | string | Y | 13 digits, valid ISBN-13 check digit, unique among active editions. Not changeable later. |
| | `pageCount` | int | N | 1–20000 |
| | `weightGrams` | int | Cond. | Required for physical formats (1–50000). Must be null for `EBOOK`. |
| | `publicationDate` | date | N | Valid date. |
| | `availabilityStatus` | enum | N | `IN_STOCK` (default), `OUT_OF_STOCK`, `PRE_ORDER`, `DISCONTINUED` |
| | `initialPrice` | Money | Y | amount > 0 (`PriceRequest.price` rules). Becomes the current price. |
| `EditionUpdateRequest` | `languageCode`, `pageCount`, `weightGrams`, `publicationDate` | | N | Same rules as create. At least one field. |
| `AvailabilityRequest` | `availabilityStatus` | enum | Y | `IN_STOCK`, `OUT_OF_STOCK`, `PRE_ORDER`, `DISCONTINUED` |
| `PriceRequest` | `price` | Money | Y | amount between 0.00 and 9999999.99, 2 decimals. Currency must be active. |
| | `effectiveFrom` | datetime | N | Default now. Must be later than the current price's `validFrom`. Must not overlap. |

### 8.3 Query parameters for `GET /books` (BK1)

| Parameter | Type | Validation |
|---|---|---|
| `categoryId` | uuid (repeatable, max 5) | Must exist. Includes descendant categories. |
| `authorId` | uuid | Must exist. |
| `publisherId` | uuid | Must exist. |
| `language` | string (repeatable) | ISO code in `ref.language`. |
| `format` | enum (repeatable) | `PAPERBACK`, `HARDCOVER`, `EBOOK`. |
| `minPrice`, `maxPrice` | decimal | ≥ 0, `minPrice` ≤ `maxPrice`, in the store currency. |
| `availability` | enum | `IN_STOCK`, `OUT_OF_STOCK`, `PRE_ORDER`. |
| `status` | enum | Only for `CATALOG_MANAGER`/`PLATFORM_ADMIN`. Others get `FORBIDDEN`. |
| `pincode` | string | 6 digits. When present, each card gets a `deliveryEstimate`. |
| `sort` | string | `publishedAt,desc` (default), `price,asc`, `price,desc`, `title,asc`, `rating,desc`. |
| `page`, `size` | int | See conventions. |

### 8.4 Response DTOs

| DTO | Fields |
|---|---|
| `AuthorRef` | `id`, `displayName`, `slug` |
| `PublisherRef` | `id`, `name`, `slug` |
| `CategoryRef` | `id`, `name`, `slug` (shown as the clickable genre tags) |
| `RatingSummary` | `average`, `count`, `histogram` (`{"1":n,...,"5":n}`) |
| `DeliveryEstimate` | `from` (date), `to` (date), `digital` (boolean, true means instant) |
| `EditionSummary` | `id`, `format`, `language`, `price` (Money), `availabilityStatus`, `deliveryEstimate` (nullable) |
| `BookSummary` (the card) | `id`, `title`, `slug`, `coverImageUrl`, `shortDescription`, `authors[]` (`AuthorRef`), `publisher` (`PublisherRef`), `genres[]` (`CategoryRef`), `defaultEdition` (`EditionSummary`), `formats[]`, `rating` (`RatingSummary`), `wishlisted` (null for guests) |
| `BookDetailResponse` | `BookSummary` fields + `subtitle`, `description`, `primaryCategory` (`CategoryRef`), `editions[]` (`EditionResponse`), `status`, `publishedAt`, `relatedCounts`, `version`, `createdAt`, `updatedAt` |
| `EditionResponse` | `id`, `bookId`, `format`, `language`, `isbn13`, `pageCount`, `weightGrams`, `publicationDate`, `availabilityStatus`, `currentPrice` (Money), `deliveryEstimate`, `version` |
| `PriceResponse` | `id`, `price` (Money), `validFrom`, `validTo` (null = current) |
| `LanguageResponse` | `code`, `name` |
| `BookFormatResponse` | `code`, `name`, `digital` |
| `CurrencyResponse` | `code`, `name`, `minorUnit` |

### 8.5 Error codes

| HTTP | Code | Meaning |
|---|---|---|
| 400 | `BOOK_INVALID_PRICE_RANGE` | `minPrice` > `maxPrice`. |
| 409 | `BOOK_SLUG_ALREADY_EXISTS` | Slug in use. |
| 409 | `BOOK_INVALID_STATE` | The action is not allowed from the book's current status. |
| 409 | `EDITION_ISBN_ALREADY_EXISTS` | ISBN-13 already used by an active edition. |
| 409 | `PRICE_PERIOD_OVERLAP` | New price overlaps an existing period. |
| 422 | `BOOK_REFERENCE_NOT_FOUND` | A publisher, author or category id in the body does not exist (`details` names the field). |
| 422 | `BOOK_NOT_PUBLISHABLE` | Needs at least one non-deleted edition with a current price, plus a cover image and a primary category. |
| 422 | `BOOK_LAST_EDITION_REQUIRED` | A published book must keep at least one edition. |
| 422 | `PRICE_EFFECTIVE_FROM_INVALID` | `effectiveFrom` is not later than the current price's start. |

---

## 9. Search

Domain: Catalog (read side, served from the search index). Path: `/search`. Results use the same visibility rules as section 8.

### 9.1 Endpoints

| # | Resource | Method | URI | Access | Req | Res | Success | Errors |
|---|---|---|---|---|---|---|---|---|
| SR1 | Book search | GET | `/search/books` | Public / Guest | query (9.2) | `SearchBooksResponse` | 200 | VF, `SEARCH_QUERY_REQUIRED`, `SEARCH_INVALID_PRICE_RANGE`, `SEARCH_UNAVAILABLE` |
| SR2 | Suggestions | GET | `/search/suggestions` | Public / Guest | query: `q`, `limit` | `SuggestionResponse` | 200 | VF, `SEARCH_UNAVAILABLE` |
| SR3 | Filter options | GET | `/search/filters` | Public / Guest | query: `categoryId` (optional) | `FilterOptionsResponse` | 200 | VF |

### 9.2 Query parameters for SR1

| Parameter | Type | Req | Validation |
|---|---|---|---|
| `q` | string | Cond. | 2–200 chars. Matches title, subtitle, description, author and publisher name. Required unless at least one filter is given. |
| `categoryId` | uuid (repeatable, max 5) | N | Must exist. Includes descendants. |
| `authorId`, `publisherId` | uuid | N | Must exist. |
| `language` | string (repeatable) | N | ISO code from `ref.language`. |
| `format` | enum (repeatable) | N | `PAPERBACK`, `HARDCOVER`, `EBOOK`. |
| `minPrice`, `maxPrice` | decimal | N | ≥ 0 and `minPrice` ≤ `maxPrice`. |
| `minRating` | decimal | N | 1–5. |
| `availability` | enum | N | `IN_STOCK`, `OUT_OF_STOCK`, `PRE_ORDER`. |
| `pincode` | string | N | 6 digits. Adds `deliveryEstimate` to each card. |
| `sort` | string | N | `relevance` (default), `price,asc`, `price,desc`, `publishedAt,desc`, `rating,desc`, `title,asc`. `relevance` needs `q`. |
| `includeFacets` | boolean | N | Default false. |
| `page`, `size` | int | N | See conventions. |

**SR2:** `q` required, 2–100 chars. `limit` 1–10, default 5.

### 9.3 Response DTOs

| DTO | Fields |
|---|---|
| `SearchBooksResponse` | `Page<BookSummary>` fields + `query`, `correctedQuery` (nullable, "did you mean"), `facets` (nullable) |
| `Facets` | `categories[]` (`id`, `name`, `count`), `languages[]` (`code`, `name`, `count`), `formats[]` (`code`, `count`), `priceBuckets[]` (`from`, `to`, `count`), `authors[]` (`id`, `displayName`, `count`), `publishers[]` (`id`, `name`, `count`) |
| `SuggestionResponse` | `books[]` (`id`, `title`, `coverImageUrl`), `authors[]` (`id`, `displayName`), `categories[]` (`id`, `name`), `publishers[]` (`id`, `name`) |
| `FilterOptionsResponse` | `languages[]`, `formats[]`, `priceRange` (`min`, `max` as Money), `sortOptions[]` (`code`, `label`), `categories[]` (`CategoryRef`) |

### 9.4 Error codes

| HTTP | Code | Meaning |
|---|---|---|
| 422 | `SEARCH_QUERY_REQUIRED` | No `q` and no filter. |
| 400 | `SEARCH_INVALID_PRICE_RANGE` | `minPrice` > `maxPrice`. |
| 503 | `SEARCH_UNAVAILABLE` | Search index unavailable. Clients may fall back to `GET /books`. |

---

## 10. Wishlist

Domain: Engagement (`/wishlist`). Tables: `engagement.wishlist`, `wishlist_item`. One wishlist per member, created on first use. Members only.

### 10.1 Endpoints

| # | Resource | Method | URI | Access | Req | Res | Success | Errors |
|---|---|---|---|---|---|---|---|---|
| WL1 | Wishlist | GET | `/wishlist` | Member | query: `page`, `size`, `sort` (`addedAt,desc` default) | `WishlistResponse` | 200 | VF, UA |
| WL2 | Wishlist item | POST | `/wishlist/items` | Member | `AddWishlistItemRequest` | `WishlistItemResponse` | 201 | VF, UA, `WISHLIST_BOOK_NOT_AVAILABLE`, `WISHLIST_ITEM_ALREADY_EXISTS`, `WISHLIST_LIMIT_REACHED` |
| WL3 | Wishlist item | DELETE | `/wishlist/items/{itemId}` | Member | none | none | 204 | UA, NF |
| WL4 | Wishlist item to cart | POST | `/wishlist/items/{itemId}/move-to-cart` | Member | `MoveToCartRequest` | `CartResponse` | 200 | VF, UA, NF, plus cart errors (11.4) |
| WL5 | Wishlist items | DELETE | `/wishlist/items` | Member | none | none | 204 | UA |

### 10.2 Request DTOs and validation

| DTO | Field | Type | Req | Validation |
|---|---|---|---|---|
| `AddWishlistItemRequest` | `bookId` | uuid | Y | Must be a published, visible book. |
| `MoveToCartRequest` | `editionId` | uuid | Y | Must be an edition of the item's book. |
| | `quantity` | int | N | Default 1. Cart rules apply (11.2). |
| | `removeFromWishlist` | boolean | N | Default true. |

### 10.3 Response DTOs

| DTO | Fields |
|---|---|
| `WishlistResponse` | `id`, `itemCount`, `items` (`Page<WishlistItemResponse>`) |
| `WishlistItemResponse` | `id`, `book` (`BookSummary`), `addedAt`, `priceWhenAdded` (Money), `currentPrice` (Money), `priceDropped` (boolean), `available` (boolean) |

### 10.4 Error codes

| HTTP | Code | Meaning |
|---|---|---|
| 409 | `WISHLIST_ITEM_ALREADY_EXISTS` | Book is already in the wishlist. The response `details` carries the existing item id. |
| 422 | `WISHLIST_BOOK_NOT_AVAILABLE` | Book is unknown, unpublished or not visible to the member. |
| 422 | `WISHLIST_LIMIT_REACHED` | Maximum 200 items. |

---

## 11. Cart

Domain: Cart (`/cart`). Tables: `cart.cart`, `cart_item`. There is one ACTIVE cart per guest session or member per store. The cart is created on first use. Access is **Guest** (guest token or member token). `X-Store-Id` selects the store.

### 11.1 Endpoints

| # | Resource | Method | URI | Access | Req | Res | Success | Errors |
|---|---|---|---|---|---|---|---|---|
| CR1 | Cart | GET | `/cart` | Guest | none | `CartResponse` | 200 | `CART_GUEST_SESSION_INVALID` |
| CR2 | Cart summary | GET | `/cart/summary` | Guest | none | `CartSummaryResponse` | 200 | `CART_GUEST_SESSION_INVALID` |
| CR3 | Cart item | POST | `/cart/items` | Guest | `AddCartItemRequest` | `CartResponse` | 201 (new line) or 200 (quantity increased) | VF, `CART_EDITION_NOT_FOUND`, `CART_EDITION_UNAVAILABLE`, `CART_QUANTITY_LIMIT_EXCEEDED`, `CART_LINE_LIMIT_REACHED`, `CART_DIGITAL_QUANTITY_INVALID`, `CART_LOCKED` |
| CR4 | Cart item | PATCH | `/cart/items/{itemId}` | Guest | `UpdateCartItemRequest` | `CartResponse` | 200 | VF, NF, `CART_QUANTITY_LIMIT_EXCEEDED`, `CART_DIGITAL_QUANTITY_INVALID`, `CART_EDITION_UNAVAILABLE`, `CART_LOCKED` |
| CR5 | Cart item | DELETE | `/cart/items/{itemId}` | Guest | none | `CartResponse` | 200 | NF, `CART_LOCKED` |
| CR6 | Cart items | DELETE | `/cart/items` | Guest | none | none | 204 | `CART_LOCKED` |
| CR7 | Cart merge | POST | `/cart/merge` | Member | `MergeCartRequest` | `CartResponse` | 200 | VF, UA, `CART_MERGE_SOURCE_INVALID` |
| CR8 | Cart price refresh | POST | `/cart/refresh-prices` | Guest | none | `CartResponse` | 200 | `CART_LOCKED` |

Notes:
- Cart item operations are merged by the server (one line per edition), so they do not take `If-Match`. The response `version` is informational.
- `AUTH` login (A5) with `guestSessionId` runs the same merge as CR7. When both carts contain an edition, quantities add up, capped at the store maximum.
- CR8 replaces each line's price snapshot with the current price.

### 11.2 Request DTOs and validation

| DTO | Field | Type | Req | Validation |
|---|---|---|---|---|
| `AddCartItemRequest` | `editionId` | uuid | Y | Must exist and belong to a visible, published book. |
| | `quantity` | int | Y | 1 to the store's `max_item_quantity_per_line` (default 10). Total after merge with an existing line must also respect the maximum. Must be 1 for digital editions. |
| `UpdateCartItemRequest` | `quantity` | int | Y | Same bounds. Use CR5 to remove (quantity 0 is rejected). |
| `MergeCartRequest` | `guestSessionId` | uuid | Y | Must be an ACTIVE or CONVERTED-by-this-member guest session with a cart. |

Further rules: a cart holds at most 50 distinct lines. Out-of-stock, pre-order-not-open or discontinued editions cannot be added.

### 11.3 Response DTOs

| DTO | Fields |
|---|---|
| `CartResponse` | `id`, `status`, `currency`, `items[]` (`CartItemResponse`), `subtotal` (Money, at snapshot prices), `totalQuantity`, `lineCount`, `hasUnavailableItems`, `hasPriceChanges`, `version` |
| `CartItemResponse` | `id`, `edition` (`EditionSummary`), `book` (`id`, `title`, `coverImageUrl`, `authors[]`), `quantity`, `unitPrice` (Money, snapshot), `currentPrice` (Money), `priceChanged`, `lineTotal` (Money), `available`, `maxQuantity` |
| `CartSummaryResponse` | `totalQuantity`, `lineCount` (the header cart badge) |

### 11.4 Error codes

| HTTP | Code | Meaning |
|---|---|---|
| 401 | `CART_GUEST_SESSION_INVALID` | Guest token is unknown, expired or converted. |
| 409 | `CART_LOCKED` | Cart is in an open checkout. Cancel or finish the checkout first. |
| 422 | `CART_EDITION_NOT_FOUND` | Edition does not exist or is not visible. |
| 422 | `CART_EDITION_UNAVAILABLE` | Edition is out of stock, discontinued or unpublished. |
| 422 | `CART_QUANTITY_LIMIT_EXCEEDED` | Over the per-line maximum. |
| 422 | `CART_LINE_LIMIT_REACHED` | More than 50 distinct lines. |
| 422 | `CART_DIGITAL_QUANTITY_INVALID` | eBook quantity must be 1. |
| 422 | `CART_MERGE_SOURCE_INVALID` | Guest session cannot be merged (unknown, already merged or empty). |

---

## 12. Orders (Checkout, Orders, Returns)

Domain: Ordering (`/checkout-sessions`, `/orders`, `/returns`). Tables: `ordering.checkout_session`, `checkout_line`, `customer_order`, `order_line`, `order_discount`, `order_address`, `order_status_history`, `return_request`, `return_line`, `return_reason`.

**Flow:** Cart → `POST /checkout-sessions` → set address, shipping method, coupon and points → `place-order` (creates the order, status `CREATED`) → pay (section 13) → order becomes `CONFIRMED` → shipment (section 14) → `DELIVERED`.

Order status values: `CREATED`, `PAYMENT_PENDING`, `PAYMENT_FAILED`, `CONFIRMED`, `SHIPPED`, `DELIVERED`, `COMPLETED`, `CANCELLED`, `RETURN_REQUESTED`, `RETURNED`, `REFUNDED`. Moves after `place-order` are made by events (payment, shipment) or by the actions below (cancel, return).

### 12.1 Endpoints: checkout

| # | Resource | Method | URI | Access | Req | Res | Success | Errors |
|---|---|---|---|---|---|---|---|---|
| CK1 | Checkout session | POST | `/checkout-sessions` | Member | none (uses the member's active cart) | `CheckoutSessionResponse` | 201 new, 200 if an open session already exists | UA, `CHECKOUT_CART_EMPTY`, `CHECKOUT_ITEMS_UNAVAILABLE`, `CHECKOUT_PRICE_CHANGED` |
| CK2 | Checkout session | GET | `/checkout-sessions/{sessionId}` | Member (owner) | none | `CheckoutSessionResponse` | 200 | UA, NF |
| CK3 | Checkout shipping address | PUT | `/checkout-sessions/{sessionId}/shipping-address` | Member (owner) | `SetShippingAddressRequest` | `CheckoutSessionResponse` | 200 | VF, UA, NF, `CHECKOUT_EXPIRED`, `CHECKOUT_INVALID_STATE`, `CHECKOUT_ADDRESS_NOT_FOUND`, `CHECKOUT_NOT_SERVICEABLE`, `CHECKOUT_SHIPPING_NOT_REQUIRED` |
| CK4 | Checkout shipping method | PUT | `/checkout-sessions/{sessionId}/shipping-method` | Member (owner) | `SelectShippingMethodRequest` | `CheckoutSessionResponse` | 200 | VF, UA, NF, `CHECKOUT_EXPIRED`, `CHECKOUT_INVALID_STATE`, `CHECKOUT_ADDRESS_REQUIRED`, `CHECKOUT_SHIPPING_METHOD_UNAVAILABLE`, `CHECKOUT_SHIPPING_NOT_REQUIRED` |
| CK5 | Checkout coupon | PUT | `/checkout-sessions/{sessionId}/coupon` | Member (owner) | `ApplyCouponRequest` | `CheckoutSessionResponse` | 200 | VF, UA, NF, `CHECKOUT_EXPIRED`, `CHECKOUT_INVALID_STATE`, `COUPON_*` (section 16.6) |
| CK6 | Checkout coupon | DELETE | `/checkout-sessions/{sessionId}/coupon` | Member (owner) | none | `CheckoutSessionResponse` | 200 | UA, NF, `CHECKOUT_INVALID_STATE` |
| CK7 | Checkout gift points | PUT | `/checkout-sessions/{sessionId}/gift-points` | Member (owner) | `RedeemGiftPointsRequest` | `CheckoutSessionResponse` | 200 | VF, UA, NF, `CHECKOUT_INVALID_STATE`, `GIFT_POINTS_INSUFFICIENT`, `GIFT_POINTS_EXCEED_ORDER_TOTAL` |
| CK8 | Checkout gift points | DELETE | `/checkout-sessions/{sessionId}/gift-points` | Member (owner) | none | `CheckoutSessionResponse` | 200 | UA, NF, `CHECKOUT_INVALID_STATE` |
| CK9 | Place order | POST | `/checkout-sessions/{sessionId}/place-order` | Member (owner) | `PlaceOrderRequest` + header `Idempotency-Key` | `OrderResponse` | 201 | VF, UA, NF, PR, `CHECKOUT_EXPIRED`, `CHECKOUT_INVALID_STATE`, `CHECKOUT_INCOMPLETE`, `CHECKOUT_PRICE_CHANGED`, `CHECKOUT_STOCK_UNAVAILABLE`, `COUPON_*`, `GIFT_POINTS_INSUFFICIENT` |
| CK10 | Checkout session | DELETE | `/checkout-sessions/{sessionId}` | Member (owner) | none | none | 204 | UA, NF, `CHECKOUT_INVALID_STATE` |

Notes:
- Each mutation recalculates `pricing` and returns the full session. These PUT and DELETE calls change independent fields, so they do not need `If-Match`.
- A session expires after 30 minutes without activity (`expiresAt`, refreshed on each call).
- CK9 locks the cart (`CART_LOCKED`) until the order is confirmed or cancelled, reserves the coupon and points, and writes the order, its lines and its address snapshots in one transaction.
- CK10 and expiry release the cart lock, coupon reservation and held points.
- If the cart contains only eBooks, address and shipping method are not required (`shippingRequired=false`).

### 12.2 Endpoints: orders

| # | Resource | Method | URI | Access | Req | Res | Success | Errors |
|---|---|---|---|---|---|---|---|---|
| OR1 | Orders (My Orders) | GET | `/orders` | Member (own), `SUPPORT` (all) | query (12.3) | `Page<OrderSummaryResponse>` | 200 | VF, UA |
| OR2 | Order | GET | `/orders/{orderId}` | Member (owner), `SUPPORT` | none | `OrderResponse` | 200 | UA, NF |
| OR3 | Order | PATCH | `/orders/{orderId}` | Member (owner), `SUPPORT` | `ModifyOrderRequest` | `OrderResponse` | 200 | VF, UA, NF, VC, PR, `ORDER_NOT_MODIFIABLE`, `ORDER_LINE_NOT_FOUND`, `ORDER_MODIFICATION_INVALID`, `CHECKOUT_NOT_SERVICEABLE` |
| OR4 | Order cancellation | POST | `/orders/{orderId}/cancel` | Member (owner), `SUPPORT` | `CancelOrderRequest` | `OrderResponse` | 200 | VF, UA, NF, VC, PR, `ORDER_NOT_CANCELLABLE` |
| OR5 | Order timeline | GET | `/orders/{orderId}/timeline` | Member (owner), `SUPPORT` | none | `OrderTimelineResponse` | 200 | UA, NF |

Notes:
- **OR3** may change the shipping address (until the first shipment is handed over) and line quantities (only while no payment is captured). Changing lines recalculates totals and cancels any open payment so the member must pay again. Fields not sent are unchanged.
- **OR4** is allowed in `CREATED`, `PAYMENT_PENDING`, `PAYMENT_FAILED`, `CONFIRMED` (before hand-over). It releases the coupon and points, cancels shipments not yet handed over, and starts a refund if a payment was captured (`CANCELLED` then `REFUNDED`).

### 12.3 Endpoints: returns

| # | Resource | Method | URI | Access | Req | Res | Success | Errors |
|---|---|---|---|---|---|---|---|---|
| RT1 | Return request | POST | `/orders/{orderId}/returns` | Member (owner) | `CreateReturnRequest` | `ReturnResponse` | 201 | VF, UA, NF, `RETURN_NOT_ALLOWED`, `RETURN_ORDER_NOT_DELIVERED`, `RETURN_WINDOW_EXPIRED`, `RETURN_REASON_INVALID`, `RETURN_LINE_NOT_RETURNABLE`, `RETURN_QUANTITY_EXCEEDED` |
| RT2 | Order returns | GET | `/orders/{orderId}/returns` | Member (owner), `SUPPORT` | none | `ReturnResponse[]` | 200 | UA, NF |
| RT3 | Returns | GET | `/returns` | Member (own), `SUPPORT` (all) | query: `status`, `orderId`, `page`, `size`, `sort` | `Page<ReturnResponse>` | 200 | VF, UA |
| RT4 | Return request | GET | `/returns/{returnId}` | Member (owner), `SUPPORT` | none | `ReturnResponse` | 200 | UA, NF |
| RT5 | Return approval | POST | `/returns/{returnId}/approve` | `SUPPORT` | `ApproveReturnRequest` | `ReturnResponse` | 200 | VF, UA, FB, NF, VC, PR, `RETURN_INVALID_STATE` |
| RT6 | Return rejection | POST | `/returns/{returnId}/reject` | `SUPPORT` | `RejectReturnRequest` | `ReturnResponse` | 200 | VF, UA, FB, NF, VC, PR, `RETURN_INVALID_STATE` |
| RT7 | Return reasons | GET | `/return-reasons` | Public | none | `ReturnReasonResponse[]` | 200 | none |

Notes:
- After **RT5** the system schedules the pickup (section 14). The return moves to `PICKUP_SCHEDULED`, `IN_TRANSIT`, `RECEIVED` and `COMPLETED` through shipment events. On `COMPLETED` the refund is initiated and the order moves to `RETURNED` and then `REFUNDED`.
- Return status values: `REQUESTED`, `APPROVED`, `REJECTED`, `PICKUP_SCHEDULED`, `IN_TRANSIT`, `RECEIVED`, `COMPLETED`.

### 12.4 Request DTOs and validation

| DTO | Field | Type | Req | Validation |
|---|---|---|---|---|
| `SetShippingAddressRequest` | `addressId` | uuid | Y | Must belong to the member and be serviceable. |
| `SelectShippingMethodRequest` | `shippingMethodCode` | string | Y | Must be one of the methods returned as available for the address (for example `STANDARD`, `EXPRESS`). |
| `ApplyCouponRequest` | `code` | string | Y | 4–40 chars, `^[A-Za-z0-9_-]+$`, case-insensitive. |
| `RedeemGiftPointsRequest` | `points` | int | Y | ≥ 1, ≤ available balance, and worth no more than the order total after coupon. |
| `PlaceOrderRequest` | `acceptTerms` | boolean | Y | Must be `true`. |
| | `notes` | string | N | ≤ 500 |
| `ModifyOrderRequest` (PATCH) | `shippingAddressId` | uuid | N | Member's own serviceable address. |
| | `lines[]` | array | N | 1–50 items. Each `{ orderLineId (uuid, Y), quantity (int, Y, 1 to store maximum) }`. Digital lines must stay 1. No duplicate `orderLineId`. At least one of `shippingAddressId` or `lines` is required. |
| `CancelOrderRequest` | `reason` | string | Y | 3–300 |
| `CreateReturnRequest` | `reasonCode` | string | Y | Must exist in `return-reasons`. |
| | `comment` | string | N | ≤ 1000 |
| | `lines[]` | array | Y | 1–50 items. Each `{ orderLineId (uuid, Y), quantity (int, Y, 1 up to delivered quantity minus quantity already in other returns) }`. No duplicate `orderLineId`. |
| `ApproveReturnRequest` | `note` | string | N | ≤ 300 |
| `RejectReturnRequest` | `reason` | string | Y | 3–300 |
| Query `GET /orders` | `status` | enum (repeatable) | N | Order status values. |
| | `from`, `to` | date | N | `from` ≤ `to`. |
| | `orderNumber` | string | N | ≤ 30. |
| | `memberId` | uuid | N | `SUPPORT` only. Members get `FORBIDDEN`. |
| | `sort` | string | N | `createdAt,desc` (default), `createdAt,asc`. |

### 12.5 Response DTOs

| DTO | Fields |
|---|---|
| `CheckoutSessionResponse` | `id`, `status` (`STARTED`, `ADDRESS_SET`, `SHIPPING_SELECTED`, `READY_TO_PLACE`, `PLACED`, `EXPIRED`), `expiresAt`, `items[]` (`CheckoutItemResponse`: `editionId`, `book` summary, `quantity`, `unitPrice`, `lineTotal`), `shippingRequired`, `shippingAddress` (`AddressResponse`), `availableShippingMethods[]` (`code`, `name`, `price`, `deliveryEstimate`), `selectedShippingMethod` (code), `coupon` (`code`, `discount` Money), `giftPoints` (`redeemed`, `available`, `discount` Money), `pricing` (`PricingBreakdown`), `version` |
| `PricingBreakdown` | `subtotal`, `tax`, `shipping`, `couponDiscount`, `giftPointsDiscount`, `total` (all Money) |
| `OrderSummaryResponse` | `id`, `orderNumber`, `status`, `placedAt`, `total` (Money), `lineCount`, `firstItems[]` (up to 3: title, cover), `hasDigitalItems`, `version` |
| `OrderResponse` | `id`, `orderNumber`, `status`, `placedAt`, `lines[]` (`OrderLineResponse`), `shippingAddress` (`OrderAddressResponse`), `shippingMethod`, `pricing` (`PricingBreakdown`), `discounts[]` (`type` COUPON or GIFT_POINTS, `code`, `points`, `amount`), `payments[]` (id, method, status, amount), `shipments[]` (id, status, trackingNumber, estimatedDelivery), `cancelReason`, `allowedActions[]` (`PAY`, `CANCEL`, `MODIFY`, `RETURN`, `REVIEW`), `version`, `createdAt` |
| `OrderLineResponse` | `id`, `lineNumber`, `editionId`, `bookId`, `title` (snapshot), `isbn13`, `fulfilmentType` (`PHYSICAL`/`DIGITAL`), `quantity`, `unitPrice`, `tax`, `lineTotal` |
| `OrderAddressResponse` | `type`, `recipientName`, `phone`, `line1`, `line2`, `city`, `state`, `pincode`, `country` |
| `OrderTimelineResponse` | `events[]`: `fromStatus`, `toStatus`, `reason`, `occurredAt`, `actorType` (`MEMBER`, `SUPPORT`, `SYSTEM`) |
| `ReturnResponse` | `id`, `requestNumber`, `orderId`, `status`, `reason` (code, description), `comment`, `lines[]` (`orderLineId`, `title`, `quantity`), `refundStatus` (nullable), `createdAt`, `version` |
| `ReturnReasonResponse` | `code`, `description` |

### 12.6 Error codes

| HTTP | Code | Meaning |
|---|---|---|
| 409 | `CHECKOUT_PRICE_CHANGED` | A price changed since the cart snapshot. Call `POST /cart/refresh-prices` and start again. |
| 409 | `CHECKOUT_STOCK_UNAVAILABLE` | An edition became unavailable. `details` lists the editions. |
| 409 | `CHECKOUT_INVALID_STATE` | Action not allowed in the session's status (for example already `PLACED`). |
| 409 | `CHECKOUT_EXPIRED` | Session expired. Start a new one. |
| 422 | `CHECKOUT_CART_EMPTY` | Active cart has no lines. |
| 422 | `CHECKOUT_ITEMS_UNAVAILABLE` | Cart contains unavailable editions. |
| 422 | `CHECKOUT_ADDRESS_NOT_FOUND` | Address not found for this member. |
| 422 | `CHECKOUT_ADDRESS_REQUIRED` | Select an address before the method. |
| 422 | `CHECKOUT_NOT_SERVICEABLE` | No shipping zone covers the pincode. |
| 422 | `CHECKOUT_SHIPPING_METHOD_UNAVAILABLE` | Method not offered for this address or weight. |
| 422 | `CHECKOUT_SHIPPING_NOT_REQUIRED` | Digital-only checkout. |
| 422 | `CHECKOUT_INCOMPLETE` | Address or shipping method missing for physical items. |
| 422 | `GIFT_POINTS_INSUFFICIENT` | Not enough available points. |
| 422 | `GIFT_POINTS_EXCEED_ORDER_TOTAL` | Points are worth more than the payable total. |
| 409 | `ORDER_NOT_MODIFIABLE` | Status or payment state does not allow the change. |
| 409 | `ORDER_NOT_CANCELLABLE` | Order is shipped, delivered or already closed. |
| 404 | `ORDER_LINE_NOT_FOUND` | A line id does not belong to the order. |
| 422 | `ORDER_MODIFICATION_INVALID` | The change is not allowed (for example quantity above the store maximum). |
| 422 | `RETURN_NOT_ALLOWED` | Store policy disables returns. |
| 422 | `RETURN_ORDER_NOT_DELIVERED` | Order is not `DELIVERED`. |
| 422 | `RETURN_WINDOW_EXPIRED` | Past `return_window_days`. |
| 422 | `RETURN_REASON_INVALID` | Unknown reason code. |
| 422 | `RETURN_LINE_NOT_RETURNABLE` | Digital lines cannot be returned. |
| 422 | `RETURN_QUANTITY_EXCEEDED` | More than delivered minus already returned. |
| 409 | `RETURN_INVALID_STATE` | Return is not in a status that allows the action. |

---

## 13. Payments

Domain: Payment (`/payments`, `/refunds`, `/wallet`). Tables: `payment.payment`, `payment_attempt`, `gateway_event`, `refund`, `wallet`, `wallet_transaction`.

Payment status values: `INITIATED`, `AUTHORISED`, `CAPTURED`, `PARTIALLY_REFUNDED`, `REFUNDED`, `FAILED`, `CANCELLED`. Refund status: `REQUESTED`, `PROCESSING`, `COMPLETED`, `FAILED`. An order can have several payments (for example wallet plus card).

### 13.1 Endpoints: payments

| # | Resource | Method | URI | Access | Req | Res | Success | Errors |
|---|---|---|---|---|---|---|---|---|
| PY1 | Payment methods | GET | `/payments/methods` | Member | query: `orderId` | `PaymentMethodResponse[]` | 200 | VF, UA, NF |
| PY2 | Payment | POST | `/orders/{orderId}/payments` | Member (owner) | `InitiatePaymentRequest` + `Idempotency-Key` | `PaymentInitiationResponse` | 201 | VF, UA, NF, PR, `PAYMENT_ORDER_NOT_PAYABLE`, `PAYMENT_ALREADY_IN_PROGRESS`, `PAYMENT_METHOD_NOT_ALLOWED`, `PAYMENT_WALLET_INSUFFICIENT_BALANCE`, `PAYMENT_WALLET_FROZEN`, `PAYMENT_WALLET_AMOUNT_INVALID`, `PAYMENT_GATEWAY_UNAVAILABLE` |
| PY3 | Order payments | GET | `/orders/{orderId}/payments` | Member (owner), `SUPPORT` | none | `PaymentResponse[]` | 200 | UA, NF |
| PY4 | Payment | GET | `/payments/{paymentId}` | Member (owner), `SUPPORT` | none | `PaymentResponse` | 200 | UA, NF |
| PY5 | Payment confirmation | POST | `/payments/{paymentId}/confirmations` | Member (owner) | `ConfirmPaymentRequest` | `PaymentResponse` | 200 | VF, UA, NF, `PAYMENT_SIGNATURE_INVALID`, `PAYMENT_AMOUNT_MISMATCH`, `PAYMENT_INVALID_STATE` |
| PY6 | Payment cancellation | POST | `/payments/{paymentId}/cancel` | Member (owner), `SUPPORT` | none | `PaymentResponse` | 200 | UA, NF, VC, PR, `PAYMENT_INVALID_STATE` |
| PY7 | Gateway webhook | POST | `/payments/webhooks/{gatewayCode}` | System (signature header) | gateway-specific JSON (stored raw) | none | 200 (also for duplicates) | `PAYMENT_WEBHOOK_SIGNATURE_INVALID`, `PAYMENT_GATEWAY_NOT_FOUND` |

Notes:
- **PY2** creates one payment per method used. With `walletAmount` it creates a `WALLET` payment (captured at once) and a second payment for the remainder. The order moves to `PAYMENT_PENDING` and then, once the total is captured, to `CONFIRMED`.
- **PY2** with the same `Idempotency-Key` returns the original result. A new key after a failed payment starts a new attempt and the order returns from `PAYMENT_FAILED` to `PAYMENT_PENDING`.
- **PY5** is the client-side confirmation after the gateway redirect or checkout widget. The server verifies the gateway signature. The webhook (PY7) is the source of truth, and both paths are idempotent.
- **PY7** de-duplicates by `externalEventId`, stores the raw payload, verifies the signature, then updates the attempt and payment. Unknown events are stored as `IGNORED`.

### 13.2 Endpoints: refunds

| # | Resource | Method | URI | Access | Req | Res | Success | Errors |
|---|---|---|---|---|---|---|---|---|
| PY8 | Refund | POST | `/payments/{paymentId}/refunds` | `SUPPORT` | `CreateRefundRequest` + `Idempotency-Key` | `RefundResponse` | 201 | VF, UA, FB, NF, PR, `PAYMENT_NOT_REFUNDABLE`, `REFUND_EXCEEDS_CAPTURED`, `REFUND_RETURN_MISMATCH` |
| PY9 | Payment refunds | GET | `/payments/{paymentId}/refunds` | Member (owner), `SUPPORT` | none | `RefundResponse[]` | 200 | UA, NF |
| PY10 | Refund | GET | `/refunds/{refundId}` | Member (owner), `SUPPORT` | none | `RefundResponse` | 200 | UA, NF |

Order cancellation (OR4) and completed returns create refunds automatically through events. **PY8** is for manual refunds such as goodwill.

### 13.3 Endpoints: wallet

| # | Resource | Method | URI | Access | Req | Res | Success | Errors |
|---|---|---|---|---|---|---|---|---|
| WA1 | Wallet | GET | `/wallet` | Member | none | `WalletResponse` | 200 | UA |
| WA2 | Wallet transactions | GET | `/wallet/transactions` | Member | query: `type`, `from`, `to`, `page`, `size` | `Page<WalletTransactionResponse>` | 200 | VF, UA |
| WA3 | Wallet adjustment | POST | `/wallet/adjustments` | `SUPPORT`, `PLATFORM_ADMIN` | `WalletAdjustmentRequest` + `Idempotency-Key` | `WalletTransactionResponse` | 201 | VF, UA, FB, PR, `WALLET_INSUFFICIENT_BALANCE`, `WALLET_FROZEN` |

The wallet is created on first use. It is credited by refunds that use the wallet destination and by staff adjustments (WA3). Customer top-up by card is **not** in this version (see schema gap 1 in section 18.4: a payment must belong to an order).

### 13.4 Request DTOs and validation

| DTO | Field | Type | Req | Validation |
|---|---|---|---|---|
| `InitiatePaymentRequest` | `method` | enum | Y | `CARD`, `UPI`, `NET_BANKING`, `WALLET`, `COD`. `COD` only if the store policy allows it and the order has physical items only. |
| | `walletAmount` | Money | N | > 0, ≤ wallet available balance, ≤ order amount due. Not allowed with `method=WALLET`. Same currency as the order. |
| | `returnUrl` | string | Cond. | Required for `CARD`, `UPI`, `NET_BANKING`. `https` URL on the allow-list of origins. ≤ 500. |
| `ConfirmPaymentRequest` | `gatewayOrderRef` | string | Y | 1–100. Must match the attempt. |
| | `gatewayPaymentRef` | string | Y | 1–100 |
| | `signature` | string | Y | 1–512. Verified against the gateway secret. |
| `CreateRefundRequest` | `amount` | Money | Y | > 0, ≤ captured amount minus refunds already issued or in progress. Same currency as the payment. |
| | `reason` | enum | Y | `ORDER_CANCELLED`, `RETURN`, `GATEWAY_ERROR`, `GOODWILL` |
| | `returnRequestId` | uuid | Cond. | Required when `reason=RETURN`. Must belong to the payment's order. |
| | `destination` | enum | N | `ORIGINAL_METHOD` (default), `WALLET` |
| | `note` | string | N | ≤ 300 |
| `WalletAdjustmentRequest` | `memberId` | uuid | Y | Must exist. |
| | `type` | enum | Y | `CREDIT`, `DEBIT` |
| | `amount` | Money | Y | > 0, scale 2 |
| | `reason` | string | Y | 3–300 |
| Query `GET /wallet/transactions` | `type` | enum | N | `CREDIT`, `DEBIT`, `HOLD`, `RELEASE` |
| | `from`, `to` | date | N | `from` ≤ `to` |

### 13.5 Response DTOs

| DTO | Fields |
|---|---|
| `PaymentMethodResponse` | `method`, `enabled` (boolean), `disabledReason` (nullable), `walletBalance` (for `WALLET`, Money) |
| `PaymentInitiationResponse` | `orderId`, `amountDue` (Money), `payments[]` (`PaymentResponse`) |
| `PaymentResponse` | `id`, `orderId`, `method`, `status`, `amount` (Money), `refundedAmount` (Money, derived), `capturedAt`, `attempts[]` (`attemptNumber`, `status`, `failureCode`, `failureMessage`, `completedAt`), `gateway` (nullable: `code`, `gatewayOrderRef`, `redirectUrl`, `clientPayload`), `version`, `createdAt` |
| `RefundResponse` | `id`, `refundNumber`, `paymentId`, `returnRequestId`, `amount` (Money), `reason`, `destination`, `status`, `completedAt`, `createdAt` |
| `WalletResponse` | `id`, `balance` (Money), `held` (Money), `available` (Money), `status` (`ACTIVE`, `FROZEN`) |
| `WalletTransactionResponse` | `id`, `type`, `amount` (Money), `referenceType` (`ORDER`, `REFUND`, `TOPUP`, `ADJUSTMENT`), `referenceId`, `createdAt` |

### 13.6 Error codes

| HTTP | Code | Meaning |
|---|---|---|
| 409 | `PAYMENT_ORDER_NOT_PAYABLE` | Order status does not allow payment (only `CREATED`, `PAYMENT_PENDING`, `PAYMENT_FAILED`). |
| 409 | `PAYMENT_ALREADY_IN_PROGRESS` | An unfinished payment already covers the amount due. |
| 409 | `PAYMENT_INVALID_STATE` | Action not allowed in the payment's status. |
| 409 | `PAYMENT_NOT_REFUNDABLE` | Payment is not `CAPTURED` or `PARTIALLY_REFUNDED`. |
| 422 | `PAYMENT_METHOD_NOT_ALLOWED` | Method disabled by store policy or order contents. |
| 422 | `PAYMENT_WALLET_INSUFFICIENT_BALANCE` | Wallet available balance below `walletAmount`. |
| 422 | `PAYMENT_WALLET_FROZEN` | Wallet status is `FROZEN`. |
| 422 | `PAYMENT_WALLET_AMOUNT_INVALID` | `walletAmount` exceeds the amount due or conflicts with `method`. |
| 422 | `PAYMENT_SIGNATURE_INVALID` | Gateway signature check failed. |
| 422 | `PAYMENT_AMOUNT_MISMATCH` | Gateway amount differs from the payment amount. |
| 422 | `REFUND_EXCEEDS_CAPTURED` | Refund total would exceed the captured amount. |
| 422 | `REFUND_RETURN_MISMATCH` | Return request is missing or belongs to another order. |
| 422 | `WALLET_INSUFFICIENT_BALANCE` | Debit adjustment would make the balance negative. |
| 409 | `WALLET_FROZEN` | Wallet is frozen. |
| 401 | `PAYMENT_WEBHOOK_SIGNATURE_INVALID` | Webhook signature check failed. |
| 404 | `PAYMENT_GATEWAY_NOT_FOUND` | Unknown or inactive gateway code. |
| 502 | `PAYMENT_GATEWAY_UNAVAILABLE` | Gateway call failed or timed out. The payment is not created. Retry with the same key. |

---

## 14. Shipping

Domain: Fulfilment (`/shipping`, `/shipments`, `/digital-entitlements`, `/carriers`, `/shipping-zones`, `/rate-cards`). Tables: `fulfilment.carrier`, `shipping_method`, `shipping_zone`, `zone_postal_area`, `rate_card`, `rate_rule`, `shipment`, `shipment_item`, `tracking_event`, `return_shipment`, `return_shipment_item`, `return_tracking_event`, `digital_entitlement`, `digital_download`.

Shipment status values: `CREATED`, `READY_TO_SHIP`, `HANDED_OVER`, `IN_TRANSIT`, `OUT_FOR_DELIVERY`, `DELIVERED`, `DELIVERY_FAILED`, `RETURNED_TO_SENDER`, `CANCELLED`.
Return shipment status values: `PICKUP_SCHEDULED`, `IN_TRANSIT`, `RECEIVED`, `CANCELLED`.
Entitlement status values: `ACTIVE`, `REVOKED`, `EXPIRED`.

Allowed shipment moves: `CREATED` → `READY_TO_SHIP` → `HANDED_OVER` → `IN_TRANSIT` → `OUT_FOR_DELIVERY` → `DELIVERED`. `OUT_FOR_DELIVERY` → `DELIVERY_FAILED` → `OUT_FOR_DELIVERY` or `RETURNED_TO_SENDER`. `CANCELLED` is allowed only from `CREATED` and `READY_TO_SHIP`.

Digital (eBook) lines never create a shipment. A `digital_entitlement` is granted by an event when the order is `CONFIRMED`. No API creates it.

### 14.1 Endpoints: customer

| # | Resource | Method | URI | Access | Req | Res | Success | Errors |
|---|---|---|---|---|---|---|---|---|
| SH1 | Shipping methods | GET | `/shipping/methods` | Public | none | `ShippingMethodResponse[]` | 200 | none |
| SH2 | Shipping rate quote | POST | `/shipping/rate-quotes` | Guest | `RateQuoteRequest` | `RateQuoteResponse` | 200 | VF, `SHIPPING_NOT_SERVICEABLE`, `SHIPPING_WEIGHT_EXCEEDED`, `SHIPPING_NO_PHYSICAL_ITEMS`, `SHIPPING_ITEM_NOT_FOUND` |
| SH3 | Delivery estimates | GET | `/shipping/delivery-estimates` | Public / Guest | query: `pincode`, `editionIds` | `DeliveryEstimateResponse[]` | 200 | VF, `SHIPPING_NOT_SERVICEABLE`, `SHIPPING_ITEM_NOT_FOUND` |
| SH4 | Order shipments | GET | `/orders/{orderId}/shipments` | Member (owner), `SUPPORT`, `STORE_ADMIN` | none | `ShipmentResponse[]` | 200 | UA, NF |
| SH5 | Shipment | GET | `/shipments/{shipmentId}` | Member (owner), `SUPPORT`, `STORE_ADMIN` | none | `ShipmentResponse` | 200 | UA, NF |
| SH6 | Shipment tracking | GET | `/shipments/{shipmentId}/tracking` | Member (owner), `SUPPORT`, `STORE_ADMIN` | none | `TrackingResponse` | 200 | UA, NF |
| SH7 | Return shipment | GET | `/returns/{returnId}/shipment` | Member (owner), `SUPPORT`, `STORE_ADMIN` | none | `ReturnShipmentResponse` | 200 | UA, NF |
| SH8 | Digital library | GET | `/digital-entitlements` | Member | query: `status`, `page`, `size` | `Page<DigitalEntitlementResponse>` | 200 | VF, UA |
| SH9 | Digital download | POST | `/digital-entitlements/{entitlementId}/downloads` | Member (owner) | none | `DownloadLinkResponse` | 201 | UA, NF, `ENTITLEMENT_NOT_ACTIVE`, `ENTITLEMENT_EXPIRED`, `ENTITLEMENT_DOWNLOAD_LIMIT_REACHED` |

Notes:
- **SH2** is used by the checkout page and by the cart for a quote before sign-in. The weight is the sum of `weightGrams × quantity` of the physical items. The rate is taken from the store's active rate card (`valid_from ≤ today ≤ valid_to`): zone of the pincode, method, and the weight band `min ≤ weight < max`. Digital items are ignored.
- **SH3** gives the SLA window (`sla_min_days` to `sla_max_days`) of the cheapest method for each edition. Digital editions return `digital=true`.
- **SH6** merges `tracking_event` rows ordered by `occurredAt` descending. The tracking URL is built from the carrier's `tracking_url_template`.
- **SH9** records a `digital_download` row (with the caller's IP) and returns a signed, single-use link valid for 5 minutes. Rejected if the number of recorded downloads has reached `maxDownloads`.
- Members see only their own orders' shipments. A shipment of another member's order returns `RESOURCE_NOT_FOUND`.

### 14.2 Endpoints: operations

| # | Resource | Method | URI | Access | Req | Res | Success | Errors |
|---|---|---|---|---|---|---|---|---|
| SH10 | Shipment | POST | `/orders/{orderId}/shipments` | `STORE_ADMIN` | `CreateShipmentRequest` | `ShipmentResponse` | 201 | VF, UA, FB, NF, `SHIPMENT_ORDER_NOT_SHIPPABLE`, `SHIPMENT_LINE_INVALID`, `SHIPMENT_QUANTITY_EXCEEDED`, `SHIPPING_METHOD_NOT_FOUND` |
| SH11 | Shipment ready | POST | `/shipments/{shipmentId}/ready` | `STORE_ADMIN` | none | `ShipmentResponse` | 200 | UA, FB, NF, VC, PR, `SHIPMENT_INVALID_STATE` |
| SH12 | Shipment hand-over | POST | `/shipments/{shipmentId}/handover` | `STORE_ADMIN` | `HandOverShipmentRequest` | `ShipmentResponse` | 200 | VF, UA, FB, NF, VC, PR, `SHIPMENT_INVALID_STATE`, `SHIPMENT_TRACKING_NUMBER_EXISTS`, `CARRIER_NOT_FOUND` |
| SH13 | Shipment cancellation | POST | `/shipments/{shipmentId}/cancel` | `STORE_ADMIN`, `SUPPORT` | `CancelShipmentRequest` | `ShipmentResponse` | 200 | VF, UA, FB, NF, VC, PR, `SHIPMENT_INVALID_STATE` |
| SH14 | Carrier webhook | POST | `/shipping/webhooks/{carrierCode}` | System (signature header) | carrier-specific JSON (mapped to tracking events) | none | 200 (also for duplicates) | `SHIPPING_WEBHOOK_SIGNATURE_INVALID`, `CARRIER_NOT_FOUND` |
| SH15 | Return pickup | POST | `/returns/{returnId}/shipment` | `STORE_ADMIN`, `SUPPORT` | `ScheduleReturnPickupRequest` | `ReturnShipmentResponse` | 201 | VF, UA, FB, NF, `RETURN_INVALID_STATE`, `RETURN_PICKUP_ALREADY_SCHEDULED`, `CARRIER_NOT_FOUND` |
| SH16 | Return receipt | POST | `/returns/{returnId}/shipment/receive` | `STORE_ADMIN` | none | `ReturnShipmentResponse` | 200 | UA, FB, NF, VC, PR, `RETURN_SHIPMENT_INVALID_STATE` |
| SH17 | Entitlement revocation | POST | `/digital-entitlements/{entitlementId}/revoke` | `SUPPORT` | `RevokeEntitlementRequest` | `DigitalEntitlementResponse` | 200 | VF, UA, FB, NF, VC, PR, `ENTITLEMENT_NOT_ACTIVE` |

Notes:
- **SH10** is also called by the system for orders that become `CONFIRMED` when the store policy sets automatic shipment creation. Staff use it for split shipments. One order line can appear in several shipments, but the total shipped quantity cannot exceed the ordered quantity.
- **SH12** sets `handedOverAt`, assigns the carrier and tracking number, and moves the order to `SHIPPED` (first shipment). When all shipments are `DELIVERED` the order moves to `DELIVERED`.
- **SH14** de-duplicates on `(shipmentId, carrierStatusCode, occurredAt)`. It rejects status moves that go backward and stores them as informational events. A `DELIVERED` event sets `deliveredAt`.
- **SH15** is the manual fallback when the automatic scheduling after RT5 failed. There is at most one return shipment per return request.
- **SH16** moves the return shipment to `RECEIVED` and the return request to `RECEIVED`.

### 14.3 Endpoints: configuration

Rate cards belong to a store (`X-Store-Id`). Carriers, shipping zones and postal areas are platform-wide.

| # | Resource | Method | URI | Access | Req | Res | Success | Errors |
|---|---|---|---|---|---|---|---|---|
| SH18 | Carriers | GET | `/carriers` | `STORE_ADMIN`, `PLATFORM_ADMIN` | query: `status`, `page`, `size` | `Page<CarrierResponse>` | 200 | VF, UA, FB |
| SH19 | Carrier | POST | `/carriers` | `PLATFORM_ADMIN` | `CarrierRequest` | `CarrierResponse` | 201 | VF, UA, FB, `CARRIER_CODE_ALREADY_EXISTS` |
| SH20 | Carrier | PUT | `/carriers/{carrierId}` | `PLATFORM_ADMIN` | `CarrierRequest` | `CarrierResponse` | 200 | VF, UA, FB, NF, VC, PR, `CARRIER_CODE_ALREADY_EXISTS` |
| SH21 | Carrier | DELETE | `/carriers/{carrierId}` | `PLATFORM_ADMIN` | none | none | 204 | UA, FB, NF, VC, PR, `CARRIER_IN_USE` |
| SH22 | Shipping zones | GET | `/shipping-zones` | `STORE_ADMIN`, `PLATFORM_ADMIN` | query: `page`, `size` | `Page<ShippingZoneResponse>` | 200 | VF, UA, FB |
| SH23 | Shipping zone | POST | `/shipping-zones` | `PLATFORM_ADMIN` | `ShippingZoneRequest` | `ShippingZoneResponse` | 201 | VF, UA, FB, `ZONE_CODE_ALREADY_EXISTS` |
| SH24 | Shipping zone | PUT | `/shipping-zones/{zoneId}` | `PLATFORM_ADMIN` | `ShippingZoneRequest` | `ShippingZoneResponse` | 200 | VF, UA, FB, NF, VC, PR, `ZONE_CODE_ALREADY_EXISTS` |
| SH25 | Shipping zone | DELETE | `/shipping-zones/{zoneId}` | `PLATFORM_ADMIN` | none | none | 204 | UA, FB, NF, VC, PR, `ZONE_IN_USE` |
| SH26 | Zone postal areas | PUT | `/shipping-zones/{zoneId}/postal-areas` | `PLATFORM_ADMIN` | `ZonePostalAreasRequest` | `ShippingZoneResponse` | 200 | VF, UA, FB, NF, `ZONE_POSTAL_AREA_NOT_FOUND`, `ZONE_POSTAL_AREA_CONFLICT` |
| SH27 | Rate cards | GET | `/rate-cards` | `STORE_ADMIN` | query: `status`, `page`, `size` | `Page<RateCardResponse>` | 200 | VF, UA, FB |
| SH28 | Rate card | POST | `/rate-cards` | `STORE_ADMIN` | `RateCardRequest` | `RateCardResponse` | 201 | VF, UA, FB, `RATE_CARD_START_ALREADY_EXISTS`, `RATE_CARD_CURRENCY_NOT_FOUND` |
| SH29 | Rate card | PUT | `/rate-cards/{rateCardId}` | `STORE_ADMIN` | `RateCardRequest` | `RateCardResponse` | 200 | VF, UA, FB, NF, VC, PR, `RATE_CARD_START_ALREADY_EXISTS`, `RATE_CARD_CURRENCY_NOT_FOUND` |
| SH30 | Rate card | DELETE | `/rate-cards/{rateCardId}` | `STORE_ADMIN` | none | none | 204 | UA, FB, NF, VC, PR |
| SH31 | Rate rules | GET | `/rate-cards/{rateCardId}/rules` | `STORE_ADMIN` | query: `zoneId`, `methodCode`, `page`, `size` | `Page<RateRuleResponse>` | 200 | VF, UA, FB, NF |
| SH32 | Rate rule | POST | `/rate-cards/{rateCardId}/rules` | `STORE_ADMIN` | `RateRuleRequest` | `RateRuleResponse` | 201 | VF, UA, FB, NF, `RATE_RULE_BAND_OVERLAP`, `RATE_RULE_REFERENCE_NOT_FOUND` |
| SH33 | Rate rule | PUT | `/rate-cards/{rateCardId}/rules/{ruleId}` | `STORE_ADMIN` | `RateRuleRequest` | `RateRuleResponse` | 200 | VF, UA, FB, NF, VC, PR, `RATE_RULE_BAND_OVERLAP`, `RATE_RULE_REFERENCE_NOT_FOUND` |
| SH34 | Rate rule | DELETE | `/rate-cards/{rateCardId}/rules/{ruleId}` | `STORE_ADMIN` | none | none | 204 | UA, FB, NF, VC, PR |

Notes:
- **SH26** replaces the zone's postal-area set. A postal area belongs to at most one zone, so zones never overlap. A pincode already in another zone returns `ZONE_POSTAL_AREA_CONFLICT`.
- Shipping methods (`STANDARD`, `EXPRESS`) are seed data and read-only through SH1. New methods are a deployment change in this version.
- Rate card periods do not overlap for the same store. A card's `validTo` is optional (open-ended).

### 14.4 Request DTOs and validation

| DTO | Field | Type | Req | Validation |
|---|---|---|---|---|
| `RateQuoteRequest` | `pincode` | string | Cond. | Common pincode rule. Required when `addressId` is absent. |
| | `addressId` | uuid | Cond. | Member's own address. Members only. Exactly one of `pincode` or `addressId`. |
| | `items[]` | array | Y | 1–50 items. Each `{ editionId (uuid, Y), quantity (int, Y, 1–100) }`. No duplicate `editionId`. |
| Query `GET /shipping/delivery-estimates` | `pincode` | string | Y | Common pincode rule. |
| | `editionIds` | uuid[] (comma-separated) | Y | 1–50 items. |
| Query `GET /digital-entitlements` | `status` | enum | N | `ACTIVE`, `REVOKED`, `EXPIRED` |
| `CreateShipmentRequest` | `shippingMethodCode` | string | N | Must exist and be `ACTIVE`. Default is the method on the order. |
| | `items[]` | array | Y | 1–50 items. Each `{ orderLineId (uuid, Y), quantity (int, Y, ≥ 1) }`. The line must belong to the order and be physical. Quantity ≤ ordered minus already shipped. No duplicate `orderLineId`. |
| `HandOverShipmentRequest` | `carrierCode` | string | Y | Must exist and be `ACTIVE`. |
| | `trackingNumber` | string | Y | 1–60, `^[A-Za-z0-9-]+$`. Unique per carrier. |
| | `estimatedDeliveryFrom`, `estimatedDeliveryTo` | date | N | `to` ≥ `from`, `from` ≥ today. |
| `CancelShipmentRequest` | `reason` | string | Y | 3–300 |
| `ScheduleReturnPickupRequest` | `carrierCode` | string | N | Must exist and be `ACTIVE`. |
| | `pickupScheduledFor` | datetime | Y | In the future, at most 14 days ahead. |
| | `pickupAddressId` | uuid | N | Defaults to the order's shipping address snapshot. |
| `RevokeEntitlementRequest` | `reason` | string | Y | 3–300 |
| `CarrierRequest` | `code` | string | Y | 2–30, `^[A-Z0-9_]+$`, unique. |
| | `name` | string | Y | 1–100 |
| | `trackingUrlTemplate` | string | N | ≤ 300, `https`, must contain `{trackingNumber}`. |
| | `status` | enum | N | `ACTIVE` (default), `INACTIVE` |
| `ShippingZoneRequest` | `code` | string | Y | 2–30, `^[A-Z0-9_]+$`, unique. |
| | `name` | string | Y | 1–100 |
| `ZonePostalAreasRequest` | `pincodes[]` | string[] | Y | 0–20000 items, each a valid pincode that exists in `ref.postal_area`. Unique values. |
| `RateCardRequest` | `name` | string | Y | 1–100 |
| | `currencyCode` | string | Y | Must exist in `ref.currency`. |
| | `validFrom` | date | Y | Unique per store among active cards. |
| | `validTo` | date | N | ≥ `validFrom`. |
| | `status` | enum | N | `ACTIVE` (default), `INACTIVE` |
| `RateRuleRequest` | `zoneId` | uuid | Y | Must exist. |
| | `shippingMethodCode` | string | Y | Must exist. |
| | `minWeightGrams` | int | Y | ≥ 0 |
| | `maxWeightGrams` | int | Y | > `minWeightGrams`. The band `[min, max)` must not overlap another band for the same card, zone and method. |
| | `price` | Money | Y | amount ≥ 0. Currency must equal the rate card's currency. |
| | `slaMinDays` | int | Y | ≥ 0 |
| | `slaMaxDays` | int | Y | ≥ `slaMinDays` |

### 14.5 Response DTOs

| DTO | Fields |
|---|---|
| `ShippingMethodResponse` | `code`, `name`, `status` |
| `RateQuoteResponse` | `pincode`, `totalWeightGrams`, `options[]` (`methodCode`, `methodName`, `price` Money, `slaMinDays`, `slaMaxDays`, `estimatedDeliveryFrom`, `estimatedDeliveryTo`) |
| `DeliveryEstimateResponse` | `editionId`, `estimate` (`DeliveryEstimate`: `from`, `to`, `digital`), `methodCode` (nullable for digital) |
| `ShipmentResponse` | `id`, `shipmentNumber`, `orderId`, `status`, `shippingMethod` (code, name), `carrier` (`code`, `name`, nullable), `trackingNumber`, `trackingUrl`, `items[]` (`orderLineId`, `title`, `quantity`), `estimatedDeliveryFrom`, `estimatedDeliveryTo`, `handedOverAt`, `deliveredAt`, `version`, `createdAt` |
| `TrackingResponse` | `shipmentId`, `status`, `trackingNumber`, `trackingUrl`, `events[]` (`status`, `description`, `location`, `occurredAt`) |
| `ReturnShipmentResponse` | `id`, `returnShipmentNumber`, `returnRequestId`, `status`, `carrier` (nullable), `trackingNumber`, `pickupScheduledFor`, `receivedAt`, `items[]` (`returnLineId`, `title`, `quantity`), `events[]` (`status`, `location`, `occurredAt`), `version` |
| `DigitalEntitlementResponse` | `id`, `orderId`, `book` (`id`, `title`, `coverImageUrl`, `authors[]`), `editionId`, `status`, `grantedAt`, `expiresAt`, `downloadsUsed`, `maxDownloads` (nullable = unlimited), `version` |
| `DownloadLinkResponse` | `url` (signed, single-use), `expiresAt`, `downloadsRemaining` (nullable) |
| `CarrierResponse` | `id`, `code`, `name`, `trackingUrlTemplate`, `status`, `AuditInfo` |
| `ShippingZoneResponse` | `id`, `code`, `name`, `postalAreaCount`, `AuditInfo`. The SH24 and SH26 responses also list `pincodes[]`. |
| `RateCardResponse` | `id`, `storeId`, `name`, `currency`, `validFrom`, `validTo`, `status`, `ruleCount`, `AuditInfo` |
| `RateRuleResponse` | `id`, `rateCardId`, `zone` (`id`, `code`), `shippingMethod` (`code`), `minWeightGrams`, `maxWeightGrams`, `price` (Money), `slaMinDays`, `slaMaxDays`, `version` |

### 14.6 Error codes

| HTTP | Code | Meaning |
|---|---|---|
| 422 | `SHIPPING_NOT_SERVICEABLE` | No shipping zone covers the pincode, or no rate rule matches it. |
| 422 | `SHIPPING_WEIGHT_EXCEEDED` | The total weight is above the highest weight band for the zone and method. |
| 422 | `SHIPPING_NO_PHYSICAL_ITEMS` | The quote contains only eBooks. |
| 422 | `SHIPPING_ITEM_NOT_FOUND` | An edition does not exist or is not visible. |
| 422 | `SHIPPING_METHOD_NOT_FOUND` | Unknown or inactive shipping method code. |
| 409 | `SHIPMENT_ORDER_NOT_SHIPPABLE` | Order is not `CONFIRMED` or `SHIPPED`. |
| 422 | `SHIPMENT_LINE_INVALID` | A line is not on the order or is a digital line. |
| 422 | `SHIPMENT_QUANTITY_EXCEEDED` | Quantity is above ordered minus already shipped. |
| 409 | `SHIPMENT_INVALID_STATE` | The action is not allowed from the shipment's status. |
| 409 | `SHIPMENT_TRACKING_NUMBER_EXISTS` | The carrier already has this tracking number. |
| 401 | `SHIPPING_WEBHOOK_SIGNATURE_INVALID` | Carrier webhook signature check failed. |
| 404 | `CARRIER_NOT_FOUND` | Unknown or inactive carrier code. |
| 409 | `CARRIER_CODE_ALREADY_EXISTS` | Carrier code in use. |
| 409 | `CARRIER_IN_USE` | Carrier is referenced by a shipment that is not closed. |
| 409 | `ZONE_CODE_ALREADY_EXISTS` | Zone code in use. |
| 409 | `ZONE_IN_USE` | Zone is referenced by an active rate rule. |
| 422 | `ZONE_POSTAL_AREA_NOT_FOUND` | A pincode is not in `ref.postal_area` (`details` lists them). |
| 409 | `ZONE_POSTAL_AREA_CONFLICT` | A pincode already belongs to another zone (`details` lists them). |
| 409 | `RATE_CARD_START_ALREADY_EXISTS` | The store already has a card with this `validFrom`. |
| 422 | `RATE_CARD_CURRENCY_NOT_FOUND` | Unknown or inactive currency. |
| 409 | `RATE_RULE_BAND_OVERLAP` | The weight band overlaps another rule for the same card, zone and method. |
| 422 | `RATE_RULE_REFERENCE_NOT_FOUND` | Zone or shipping method does not exist, or the price currency differs from the card. |
| 409 | `RETURN_PICKUP_ALREADY_SCHEDULED` | The return already has a return shipment. |
| 409 | `RETURN_SHIPMENT_INVALID_STATE` | The return shipment is not `PICKUP_SCHEDULED` or `IN_TRANSIT`. |
| 409 | `ENTITLEMENT_NOT_ACTIVE` | Entitlement is `REVOKED` or `EXPIRED`. |
| 410 | `ENTITLEMENT_EXPIRED` | `expiresAt` has passed. |
| 422 | `ENTITLEMENT_DOWNLOAD_LIMIT_REACHED` | `maxDownloads` reached. |

---

## 15. Reviews

Domain: Review (`/books/{bookId}/reviews`, `/reviews`, `/moderation/reviews`). Tables: `review.review`, `review_moderation`, `mv_book_rating_summary`.

Review status values: `PENDING_MODERATION`, `PUBLISHED`, `REJECTED`, `REMOVED`.

Rules:
- A member has at most one review per book (a soft-deleted review frees the slot).
- A review is a **verified purchase** (`verifiedPurchase=true`, `order_id` set) when the member has a `DELIVERED` or `COMPLETED` order that contains the book. The server finds the order. The client does not send it. Other members may still review, and the review is marked unverified.
- A new review starts as `PENDING_MODERATION`. Only `PUBLISHED` reviews are visible to others and counted in the rating summary.
- Editing a `PUBLISHED` or `REJECTED` review sends it back to `PENDING_MODERATION`.
- `REMOVED` is final. The member cannot edit it.
- The rating summary is a materialized view. It is refreshed asynchronously, so a new rating can take up to 5 minutes to appear.

### 15.1 Endpoints: customer

| # | Resource | Method | URI | Access | Req | Res | Success | Errors |
|---|---|---|---|---|---|---|---|---|
| RV1 | Book reviews | GET | `/books/{bookId}/reviews` | Public / Guest | query (15.3) | `Page<ReviewResponse>` | 200 | VF, NF |
| RV2 | Book rating summary | GET | `/books/{bookId}/rating-summary` | Public / Guest | none | `RatingSummary` (8.4) | 200 | NF |
| RV3 | Book review | POST | `/books/{bookId}/reviews` | Member | `CreateReviewRequest` | `ReviewResponse` | 201 | VF, UA, NF, `REVIEW_ALREADY_EXISTS`, `REVIEW_BOOK_NOT_AVAILABLE` |
| RV4 | Review | GET | `/reviews/{reviewId}` | Public (if `PUBLISHED`), Member (owner), `MODERATOR` | none | `ReviewResponse` | 200 | NF |
| RV5 | Review | PUT | `/reviews/{reviewId}` | Member (owner) | `UpdateReviewRequest` | `ReviewResponse` | 200 | VF, UA, NF, VC, PR, `REVIEW_NOT_EDITABLE` |
| RV6 | Review | DELETE | `/reviews/{reviewId}` | Member (owner) | none | none | 204 | UA, NF, VC, PR |
| RV7 | My reviews | GET | `/users/me/reviews` | Member | query: `status`, `page`, `size`, `sort` | `Page<ReviewResponse>` | 200 | VF, UA |

Notes:
- **RV1** returns only `PUBLISHED` reviews. When the caller is a member, their own review of the book (any status) is returned in the extra field `myReview` of the page, not mixed into `content`.
- **RV3** requires the book to be `PUBLISHED` and visible to the member.
- A review owned by another member that is not `PUBLISHED` returns `RESOURCE_NOT_FOUND` on RV4.

### 15.2 Endpoints: moderation

| # | Resource | Method | URI | Access | Req | Res | Success | Errors |
|---|---|---|---|---|---|---|---|---|
| RV8 | Moderation queue | GET | `/moderation/reviews` | `MODERATOR` | query: `status` (default `PENDING_MODERATION`), `bookId`, `from`, `to`, `page`, `size` | `Page<ModerationReviewResponse>` | 200 | VF, UA, FB |
| RV9 | Review approval | POST | `/reviews/{reviewId}/approve` | `MODERATOR` | `ApproveReviewRequest` | `ReviewResponse` | 200 | VF, UA, FB, NF, VC, PR, `REVIEW_INVALID_STATE` |
| RV10 | Review rejection | POST | `/reviews/{reviewId}/reject` | `MODERATOR` | `RejectReviewRequest` | `ReviewResponse` | 200 | VF, UA, FB, NF, VC, PR, `REVIEW_INVALID_STATE` |
| RV11 | Review removal | POST | `/reviews/{reviewId}/remove` | `MODERATOR` | `RejectReviewRequest` | `ReviewResponse` | 200 | VF, UA, FB, NF, VC, PR, `REVIEW_INVALID_STATE` |
| RV12 | Moderation history | GET | `/reviews/{reviewId}/moderation-history` | `MODERATOR` | none | `ModerationDecisionResponse[]` | 200 | UA, FB, NF |

Notes:
- Moves: approve `PENDING_MODERATION` → `PUBLISHED`. Reject `PENDING_MODERATION` → `REJECTED`. Remove `PUBLISHED` → `REMOVED`.
- Each decision writes one append-only `review_moderation` row. A removal is stored with the decision `REJECTED` and its reason, because the schema only allows `APPROVED` and `REJECTED`.
- The member is notified of every decision through the notification context (no API here).

### 15.3 Request DTOs and validation

| DTO | Field | Type | Req | Validation |
|---|---|---|---|---|
| `CreateReviewRequest` | `rating` | int | Y | 1–5 |
| | `title` | string | N | 1–200 |
| | `body` | string | Y | 10–5000 characters after trimming. Not only whitespace or repeated characters. |
| `UpdateReviewRequest` | `rating` | int | Y | 1–5 |
| | `title` | string | N | 1–200. `null` clears it. |
| | `body` | string | Y | 10–5000 |
| `ApproveReviewRequest` | `note` | string | N | ≤ 500 |
| `RejectReviewRequest` | `reason` | string | Y | 3–500 |
| Query `GET /books/{bookId}/reviews` | `rating` | int (repeatable) | N | 1–5 |
| | `verifiedOnly` | boolean | N | Default false. |
| | `sort` | string | N | `createdAt,desc` (default), `createdAt,asc`, `rating,desc`, `rating,asc` |
| Query `GET /users/me/reviews` | `status` | enum | N | Review status values. |
| Query `GET /moderation/reviews` | `status` | enum | N | Review status values. |
| | `from`, `to` | date | N | `from` ≤ `to`. |

### 15.4 Response DTOs

| DTO | Fields |
|---|---|
| `ReviewResponse` | `id`, `bookId`, `rating`, `title`, `body`, `verifiedPurchase`, `reviewer` (`displayName`: first name plus last initial), `status` (included only for the owner and `MODERATOR`), `rejectionReason` (owner only, when `REJECTED` or `REMOVED`), `createdAt`, `updatedAt`, `version` |
| `ReviewPage` (RV1) | `Page<ReviewResponse>` fields + `myReview` (nullable `ReviewResponse`) |
| `ModerationReviewResponse` | `ReviewResponse` + `memberId`, `book` (`id`, `title`), `submittedAt`, `previousDecisions` (count) |
| `ModerationDecisionResponse` | `id`, `decision` (`APPROVED`, `REJECTED`), `reason`, `moderatorId`, `decidedAt` |

### 15.5 Error codes

| HTTP | Code | Meaning |
|---|---|---|
| 409 | `REVIEW_ALREADY_EXISTS` | The member already reviewed this book. `details` carries the existing review id. |
| 409 | `REVIEW_NOT_EDITABLE` | The review is `REMOVED`. |
| 409 | `REVIEW_INVALID_STATE` | The moderation action is not allowed from the review's status. |
| 422 | `REVIEW_BOOK_NOT_AVAILABLE` | The book is unknown, unpublished or not visible to the member. |

---

## 16. Coupons and Gift Points

Domain: Promotion (`/coupons`, `/gift-points`). Tables: `promotion.coupon`, `coupon_category`, `coupon_redemption`, `gift_points_account`, `points_transaction`.

Coupon status values: `DRAFT`, `ACTIVE`, `INACTIVE`, `EXPIRED`, `EXHAUSTED`. Discount types: `PERCENT`, `FLAT`, `FREE_SHIPPING`. Redemption status: `RESERVED`, `REDEEMED`, `RELEASED`, `REVERSED`.

Rules:
- A coupon is usable when its status is `ACTIVE` and `validFrom ≤ now < validTo`. A background job moves coupons to `EXPIRED` after `validTo` and to `EXHAUSTED` when redemptions (`RESERVED` + `REDEEMED`) reach `globalUsageLimit`.
- Applying a coupon at checkout (CK5) only validates and shows the discount. **Placing the order (CK9) reserves it.** Payment confirmation turns the reservation into `REDEEMED`. Order cancellation or a failed or expired checkout turns it into `RELEASED`. A completed full refund turns it into `REVERSED`.
- Category-limited coupons count only the lines of those categories (including descendant categories) when checking `minOrderAmount` and calculating the discount.
- `PERCENT` discounts are capped by `maxDiscountAmount` when given. `FLAT` is capped at the eligible subtotal. `FREE_SHIPPING` removes the shipping charge.
- Gift points: 1 point is worth `store_policy.gift_point_value_amount` of the order currency. Points are earned at `store_policy.points_earn_rate` when an order is `COMPLETED`. Redemption holds points at place-order (`RESERVE`), converts them at confirmation (`REDEEM`), and returns them on cancellation (`RELEASE`). The balance changes only through the ledger.

### 16.1 Endpoints: coupon administration

Store-scoped coupons (with `storeId`) are managed by `STORE_ADMIN` of that store. Platform-wide coupons (`storeId` null) need `PLATFORM_ADMIN`.

| # | Resource | Method | URI | Access | Req | Res | Success | Errors |
|---|---|---|---|---|---|---|---|---|
| CP1 | Coupons | GET | `/coupons` | `STORE_ADMIN`, `PLATFORM_ADMIN` | query (16.4) | `Page<CouponResponse>` | 200 | VF, UA, FB |
| CP2 | Coupon | POST | `/coupons` | `STORE_ADMIN`, `PLATFORM_ADMIN` | `CouponRequest` | `CouponResponse` (status `DRAFT`) | 201 | VF, UA, FB, `COUPON_CODE_ALREADY_EXISTS`, `COUPON_CATEGORY_NOT_FOUND` |
| CP3 | Coupon | GET | `/coupons/{couponId}` | `STORE_ADMIN`, `PLATFORM_ADMIN` | none | `CouponResponse` | 200 | UA, FB, NF |
| CP4 | Coupon | PUT | `/coupons/{couponId}` | `STORE_ADMIN`, `PLATFORM_ADMIN` | `CouponRequest` | `CouponResponse` | 200 | VF, UA, FB, NF, VC, PR, `COUPON_CODE_ALREADY_EXISTS`, `COUPON_NOT_EDITABLE`, `COUPON_CATEGORY_NOT_FOUND` |
| CP5 | Coupon | DELETE | `/coupons/{couponId}` | `STORE_ADMIN`, `PLATFORM_ADMIN` | none | none | 204 | UA, FB, NF, VC, PR, `COUPON_NOT_EDITABLE`, `COUPON_HAS_REDEMPTIONS` |
| CP6 | Coupon activation | POST | `/coupons/{couponId}/activate` | `STORE_ADMIN`, `PLATFORM_ADMIN` | none | `CouponResponse` | 200 | UA, FB, NF, VC, PR, `COUPON_INVALID_STATE` |
| CP7 | Coupon deactivation | POST | `/coupons/{couponId}/deactivate` | `STORE_ADMIN`, `PLATFORM_ADMIN` | none | `CouponResponse` | 200 | UA, FB, NF, VC, PR, `COUPON_INVALID_STATE` |
| CP8 | Coupon categories | PUT | `/coupons/{couponId}/categories` | `STORE_ADMIN`, `PLATFORM_ADMIN` | `CouponCategoriesRequest` | `CouponResponse` | 200 | VF, UA, FB, NF, VC, PR, `COUPON_NOT_EDITABLE`, `COUPON_CATEGORY_NOT_FOUND` |
| CP9 | Coupon redemptions | GET | `/coupons/{couponId}/redemptions` | `STORE_ADMIN`, `PLATFORM_ADMIN`, `SUPPORT` | query: `status`, `memberId`, `from`, `to`, `page`, `size` | `Page<RedemptionResponse>` | 200 | VF, UA, FB, NF |

Notes:
- **CP4** edit rules. `DRAFT`: every field. `ACTIVE` and `INACTIVE`: only `description`, `validTo` (can only move later), `globalUsageLimit` and `perMemberUsageLimit` (can only increase, and not below the current redemption count). `EXPIRED` and `EXHAUSTED`: nothing. Other changes return `COUPON_NOT_EDITABLE`.
- **CP5** is allowed only for `DRAFT` coupons. A coupon that has any redemption returns `COUPON_HAS_REDEMPTIONS`. Deactivate it instead.
- **CP6** is allowed from `DRAFT` and `INACTIVE` while `validTo` is in the future. **CP7** only from `ACTIVE`.
- **CP8** replaces the category set. An empty list means the coupon applies to all categories.

### 16.2 Endpoints: customer

| # | Resource | Method | URI | Access | Req | Res | Success | Errors |
|---|---|---|---|---|---|---|---|---|
| CP10 | Available coupons | GET | `/coupons/available` | Member | query: `checkoutSessionId` (optional), `page`, `size` | `Page<AvailableCouponResponse>` | 200 | VF, UA, NF |
| CP11 | Coupon validation | POST | `/coupons/validate` | Member | `ValidateCouponRequest` | `CouponValidationResponse` | 200 | VF, UA, NF, `COUPON_*` (16.6) |

Notes:
- **CP10** lists `ACTIVE` coupons in their validity window that are not exhausted for this member. When `checkoutSessionId` is given, each entry also says whether it applies to the session (`applicable`, `notApplicableReason`) and the `estimatedDiscount`. Internal fields (usage counters) are not shown.
- **CP11** performs the same checks as CK5 without changing the session. `/coupons/available` and `/coupons/validate` are fixed paths and take precedence over `/coupons/{couponId}`.

### 16.3 Endpoints: gift points

| # | Resource | Method | URI | Access | Req | Res | Success | Errors |
|---|---|---|---|---|---|---|---|---|
| GP1 | Gift points | GET | `/gift-points` | Member | none | `GiftPointsResponse` | 200 | UA |
| GP2 | Gift point transactions | GET | `/gift-points/transactions` | Member | query: `type`, `from`, `to`, `page`, `size` | `Page<PointsTransactionResponse>` | 200 | VF, UA |
| GP3 | Gift point adjustment | POST | `/gift-points/adjustments` | `SUPPORT`, `PLATFORM_ADMIN` | `PointsAdjustmentRequest` + `Idempotency-Key` | `PointsTransactionResponse` | 201 | VF, UA, FB, NF, PR, `GIFT_POINTS_INSUFFICIENT` |

The account is created on first use. The member balance moves only through the ledger. **GP3** writes an `ADJUST` entry (positive or negative).

### 16.4 Request DTOs and validation

| DTO | Field | Type | Req | Validation |
|---|---|---|---|---|
| `CouponRequest` | `code` | string | Y | 4–40, `^[A-Z0-9_-]+$` (input is upper-cased). Unique among active coupons, case-insensitive. |
| | `description` | string | N | ≤ 300 |
| | `discountType` | enum | Y | `PERCENT`, `FLAT`, `FREE_SHIPPING` |
| | `discountValue` | decimal | Cond. | `PERCENT`: > 0 and ≤ 100. `FLAT`: > 0, 2 decimals. `FREE_SHIPPING`: must be null. |
| | `currencyCode` | string | Cond. | Required for `FLAT`. Must exist in `ref.currency`. |
| | `maxDiscountAmount` | Money | N | ≥ 0. Only for `PERCENT`. |
| | `minOrderAmount` | Money | N | ≥ 0 |
| | `validFrom` | datetime | Y | Any time. Must be before `validTo`. |
| | `validTo` | datetime | Y | After `validFrom` and in the future when creating. |
| | `globalUsageLimit` | int | N | ≥ 1. Null means unlimited. |
| | `perMemberUsageLimit` | int | N | ≥ 1, and ≤ `globalUsageLimit` when both are set. |
| | `storeId` | uuid | N | Null means all stores (`PLATFORM_ADMIN` only). Must exist. `STORE_ADMIN` must manage this store. |
| | `categoryIds` | uuid[] | N | 0–50 unique, existing category ids. |
| `CouponCategoriesRequest` | `categoryIds` | uuid[] | Y | 0–50 unique, existing category ids. |
| `ValidateCouponRequest` | `code` | string | Y | 4–40, `^[A-Za-z0-9_-]+$` |
| | `checkoutSessionId` | uuid | Y | The member's own open session. |
| `PointsAdjustmentRequest` | `memberId` | uuid | Y | Must exist. |
| | `points` | int | Y | Non-zero. -1,000,000 to 1,000,000. A negative value cannot take the balance below 0. |
| | `reason` | string | Y | 3–300 |
| | `expiresAt` | datetime | N | Only for positive adjustments. In the future. |
| Query `GET /coupons` | `q` | string | N | 2–40, partial match on code or description. |
| | `status` | enum (repeatable) | N | Coupon status values. |
| | `discountType` | enum | N | `PERCENT`, `FLAT`, `FREE_SHIPPING` |
| | `validOn` | date | N | Coupons whose window covers this date. |
| | `storeId` | uuid | N | |
| | `sort` | string | N | `createdAt,desc` (default), `validTo,asc`, `code,asc` |
| Query `GET /coupons/{couponId}/redemptions` | `status` | enum | N | Redemption status values. |
| | `from`, `to` | date | N | `from` ≤ `to`. |
| Query `GET /gift-points/transactions` | `type` | enum | N | `EARN`, `RESERVE`, `RELEASE`, `REDEEM`, `EXPIRE`, `ADJUST` |
| | `from`, `to` | date | N | `from` ≤ `to`. |

### 16.5 Response DTOs

| DTO | Fields |
|---|---|
| `CouponResponse` | `id`, `code`, `description`, `discountType`, `discountValue`, `currency`, `maxDiscountAmount`, `minOrderAmount`, `validFrom`, `validTo`, `globalUsageLimit`, `perMemberUsageLimit`, `storeId`, `categories[]` (`CategoryRef`), `status`, `usage` (`reserved`, `redeemed`), `version`, `AuditInfo` |
| `AvailableCouponResponse` | `code`, `description`, `discountType`, `discountValue`, `maxDiscountAmount`, `minOrderAmount`, `validTo`, `categories[]` (`CategoryRef`), `applicable` (nullable), `notApplicableReason` (nullable), `estimatedDiscount` (Money, nullable) |
| `CouponValidationResponse` | `code`, `valid` (always true here, errors are returned as `COUPON_*`), `discountType`, `estimatedDiscount` (Money), `freeShipping` (boolean), `eligibleSubtotal` (Money) |
| `RedemptionResponse` | `id`, `couponId`, `memberId`, `orderId`, `discountAmount` (Money), `status`, `reservedAt`, `redeemedAt`, `releasedAt` |
| `GiftPointsResponse` | `balance`, `held`, `available`, `pointValue` (Money per point), `availableValue` (Money), `expiringSoon[]` (`points`, `expiresAt`, within 30 days) |
| `PointsTransactionResponse` | `id`, `type`, `points` (signed), `orderId`, `expiresAt`, `createdAt` |

### 16.6 Error codes

| HTTP | Code | Meaning |
|---|---|---|
| 404 | `COUPON_NOT_FOUND` | No coupon with this code, or it is not visible to the member. |
| 409 | `COUPON_CODE_ALREADY_EXISTS` | Another active coupon uses the code. |
| 409 | `COUPON_NOT_EDITABLE` | The coupon's status or the field does not allow this change. `details` names the fields. |
| 409 | `COUPON_HAS_REDEMPTIONS` | Coupon has redemptions and cannot be deleted. |
| 409 | `COUPON_INVALID_STATE` | Activate or deactivate is not allowed from the current status. |
| 422 | `COUPON_CATEGORY_NOT_FOUND` | A category id does not exist (`details` lists them). |
| 422 | `COUPON_NOT_ACTIVE` | Coupon is `DRAFT` or `INACTIVE`. |
| 422 | `COUPON_NOT_YET_VALID` | Current time is before `validFrom`. |
| 422 | `COUPON_EXPIRED` | Current time is after `validTo`. |
| 422 | `COUPON_USAGE_LIMIT_REACHED` | The global usage limit is used up. |
| 422 | `COUPON_MEMBER_LIMIT_REACHED` | The member reached `perMemberUsageLimit`. |
| 422 | `COUPON_MIN_ORDER_NOT_MET` | Eligible subtotal is below `minOrderAmount`. `details` carries the shortfall. |
| 422 | `COUPON_NOT_APPLICABLE` | No cart line belongs to the coupon's categories, the coupon is for another store, or the currency differs. |
| 422 | `COUPON_ALREADY_APPLIED` | The session already has a coupon. Remove it first (CK6). |
| 422 | `GIFT_POINTS_INSUFFICIENT` | Not enough available points. Used by CK7, CK9 and GP3. |

---

## 17. Recommendations

Domain: Recommendation (`/recommendations`). Tables: `recommendation.taste_profile`, `category_affinity`, `author_affinity`, `bestseller_list`, `bestseller_entry`, `related_book`. New launches are derived from the catalog (`publishedAt`) and have no table.

These calls feed the three home-page rows in the wireframe: **Recommended for You**, **Bestsellers this Month** and **New Launches**. Product pages and the cart use the related-book calls (up-sell and cross-sell).

Rules:
- Every list contains only `PUBLISHED`, visible, available books. Books the member already bought are removed from personalised lists.
- `strategy` says how the list was built: `PERSONALIZED` (member taste profile built from order history), `POPULAR` (fallback for guests and for members with no history), `CATEGORY_BASED`, `MANUAL` (curated related books), `NEW_LAUNCH`, `BESTSELLER`.
- The taste profile and bestseller lists are rebuilt by background jobs, so results are eventually consistent.

### 17.1 Endpoints: customer

| # | Resource | Method | URI | Access | Req | Res | Success | Errors |
|---|---|---|---|---|---|---|---|---|
| RC1 | Home recommendations | GET | `/recommendations/home` | Public / Guest | query: `limit` | `HomeRecommendationsResponse` | 200 | VF |
| RC2 | Recommended for you | GET | `/recommendations/for-you` | Public / Guest | query: `categoryId`, `limit` | `RecommendationListResponse` | 200 | VF, NF |
| RC3 | Bestsellers | GET | `/recommendations/bestsellers` | Public / Guest | query: `window`, `categoryId`, `limit` | `BestsellerListResponse` | 200 | VF, NF |
| RC4 | New launches | GET | `/recommendations/new-launches` | Public / Guest | query: `categoryId`, `days`, `limit` | `RecommendationListResponse` | 200 | VF, NF |
| RC5 | Related books | GET | `/recommendations/books/{bookId}/related` | Public / Guest | query: `type`, `limit` | `RecommendationListResponse` | 200 | VF, NF |
| RC6 | Cart recommendations | GET | `/recommendations/cart` | Guest | query: `type`, `limit` | `RecommendationListResponse` | 200 | VF, `CART_GUEST_SESSION_INVALID` |
| RC7 | Personalisation data | DELETE | `/recommendations/profile` | Member | none | none | 204 | UA |

Notes:
- **RC1** returns the three rows in one call to save round trips. If one row fails the others are still returned and the failed row is `null` with an entry in `warnings[]`.
- **RC5** `type=UPSELL` gives better or larger editions and bundles. `type=CROSS_SELL` gives complementary books. When `type` is absent both are returned in separate lists.
- **RC6** uses the caller's active cart to find up-sell and cross-sell books and excludes books already in the cart.
- **RC7** deletes the member's taste profile and affinity rows (privacy reset). The profile is rebuilt from future orders only.

### 17.2 Endpoints: administration

| # | Resource | Method | URI | Access | Req | Res | Success | Errors |
|---|---|---|---|---|---|---|---|---|
| RC8 | Related-book set | PUT | `/recommendations/books/{bookId}/related` | `CATALOG_MANAGER` | `ReplaceRelatedBooksRequest` | `RelatedBooksConfigResponse` | 200 | VF, UA, FB, NF, `RELATED_BOOK_INVALID` |
| RC9 | Related book | DELETE | `/recommendations/books/{bookId}/related/{relatedBookId}` | `CATALOG_MANAGER` | query: `type` (required) | none | 204 | VF, UA, FB, NF |
| RC10 | Bestseller refresh | POST | `/recommendations/bestsellers/refresh` | `CATALOG_MANAGER`, `PLATFORM_ADMIN` | `RefreshBestsellersRequest` | `JobAcceptedResponse` | 202 | VF, UA, FB, `RECOMMENDATION_REFRESH_IN_PROGRESS` |

Notes:
- **RC8** replaces the whole set for one relation type. The order of `relatedBookIds` becomes `sort_order`. An empty array removes all related books of that type. There is no `If-Match`. The call is idempotent.
- **RC10** is asynchronous. It rebuilds the bestseller list of the selected window and category from completed sales and returns the job id. Only one refresh per window and category runs at a time.

### 17.3 Request DTOs and validation

| DTO | Field | Type | Req | Validation |
|---|---|---|---|---|
| Query (all customer calls) | `limit` | int | N | 1–50. Default 12 (RC1: items per row, default 10). |
| | `categoryId` | uuid | N | Must exist. Includes descendants. |
| Query RC3 | `window` | enum | N | `WEEK`, `MONTH` (default). |
| Query RC4 | `days` | int | N | 1–90, default 30. Books with `publishedAt` inside the last `days` days. |
| Query RC5, RC6 | `type` | enum | N | `UPSELL`, `CROSS_SELL`. |
| Query RC9 | `type` | enum | Y | `UPSELL`, `CROSS_SELL`. |
| `ReplaceRelatedBooksRequest` | `type` | enum | Y | `UPSELL`, `CROSS_SELL` |
| | `relatedBookIds` | uuid[] | Y | 0–20 unique ids. Must not contain `bookId`. Each must be an existing book. |
| `RefreshBestsellersRequest` | `window` | enum | Y | `WEEK`, `MONTH` |
| | `categoryId` | uuid | N | Must exist. Null means the overall list. |

### 17.4 Response DTOs

| DTO | Fields |
|---|---|
| `RecommendationListResponse` | `strategy`, `title` (for example "Recommended for You"), `items[]` (`BookSummary`, section 8.4), `generatedAt` |
| `HomeRecommendationsResponse` | `recommendedForYou`, `bestsellers`, `newLaunches` (each a `RecommendationListResponse`, nullable), `warnings[]` (`row`, `code`) |
| `BestsellerListResponse` | `window`, `windowStart`, `windowEnd`, `categoryId`, `generatedAt`, `items[]` (`rank`, `salesCount` (admin callers only), `book` (`BookSummary`)) |
| `RelatedBooksConfigResponse` | `bookId`, `type`, `items[]` (`relatedBookId`, `title`, `sortOrder`) |
| `JobAcceptedResponse` | `jobId`, `status` (`ACCEPTED`), `statusUrl` |

### 17.5 Error codes

| HTTP | Code | Meaning |
|---|---|---|
| 422 | `RELATED_BOOK_INVALID` | A related id equals the book, does not exist, or is a duplicate (`details` lists the ids). |
| 409 | `RECOMMENDATION_REFRESH_IN_PROGRESS` | A refresh for this window and category is already running. |

---

## 18. Traceability to the Domain Model

### 18.1 API domains

| # | Requested domain | Section | Base paths | Bounded context and schema | Endpoint prefix |
|---|---|---|---|---|---|
| 1 | Authentication | 3 | `/auth` | Identity and Access (`identity`) | A |
| 2 | Users | 4 | `/users`, `/roles`, `/entitlements`, `/postal-areas` | Identity and Access (`identity`, `ref`) | U |
| 3 | Authors | 5 | `/authors`, `/users/me/followed-authors` | Catalog (`catalog`), Engagement (`engagement`) | AU |
| 4 | Publishers | 6 | `/publishers` | Catalog (`catalog`) | PB |
| 5 | Categories | 7 | `/categories` | Catalog (`catalog`) | CT |
| 6 | Books | 8 | `/books`, `/reference` | Catalog (`catalog`, `ref`) | BK |
| 7 | Search | 9 | `/search` | Catalog read side (search index) | SR |
| 8 | Wishlist | 10 | `/wishlist` | Engagement (`engagement`) | WL |
| 9 | Cart | 11 | `/cart` | Cart (`cart`) | CR |
| 10 | Orders | 12 | `/checkout-sessions`, `/orders`, `/returns`, `/return-reasons` | Ordering (`ordering`) | CK, OR, RT |
| 11 | Payments | 13 | `/payments`, `/refunds`, `/wallet` | Payment (`payment`) | PY, WA |
| 12 | Shipping | 14 | `/shipping`, `/shipments`, `/digital-entitlements`, `/carriers`, `/shipping-zones`, `/rate-cards` | Fulfilment (`fulfilment`) | SH |
| 13 | Reviews | 15 | `/books/{id}/reviews`, `/reviews`, `/moderation/reviews` | Review (`review`) | RV |
| 14 | Coupons | 16 | `/coupons`, `/gift-points` | Promotion (`promotion`) | CP, GP |
| 15 | Recommendations | 17 | `/recommendations` | Recommendation (`recommendation`) | RC |

### 18.2 Wireframe and architecture traceability

| Source (diagram or wireframe) | API |
|---|---|
| Member: guest and registered users, login and logout, role and entitlement | A1–A9, U1–U20, guest token (A-section) |
| Store: create stores, catalogs, store policies | Store administration is **out of this API document** (see 18.4). Store policy values are read by shipping, order, payment and coupon rules. |
| Catalog: browse by entitlement, by category and brand, recommended from order history, up-sell and cross-sell | BK1–BK2, CT1, SR1–SR3, RC1–RC6 |
| Order: create and modify order, checkout, confirm, cancel, return, history, gift points and coupons | CK1–CK10, OR1–OR5, RT1–RT7, CP10–CP11, GP1–GP2 |
| Payment: gateway payment, refund, payment confirmation, gift and wallet | PY1–PY10, WA1–WA3 |
| Shipping: rate calculation, approximate delivery time, return shipment | SH1–SH3, SH7, SH15–SH16 |
| Home page "Recommended for You", "Bestsellers this Month", "New Launches" | RC1–RC4 |
| Top bar: My Orders, My Wishlist, My Writers, cart badge, profile | OR1, WL1, AU9, CR2, U1 |
| Left menu: genre list | CT1 |
| Filters: language, format, price range, sort, search box | BK1 (8.3), SR1 (9.2), SR3 |
| Book card: cover, title, author links, short description, format, genre tags, price, "Delivery by" | `BookSummary` and `DeliveryEstimate` (8.4), SH3 |

### 18.3 Cross-cutting design rules applied

| Rule | Where |
|---|---|
| Soft delete on every `DELETE`, history preserved | Conventions (section 1) |
| Optimistic locking with `version` and `If-Match` | Every `PUT`, `PATCH`, action and `DELETE` on a mutable resource (except cart, checkout and set-replace calls, which say so) |
| Idempotency for money and order creation | CK9, PY2, PY8, WA3, GP3 |
| Order totals are never stored. They are derived from lines, discounts and shipping | `PricingBreakdown` (12.5) |
| Cross-context references are logical, with no database foreign keys | The APIs validate them by calling the owning context |
| Append-only data has no update or delete endpoint | Tracking events, points ledger, moderation decisions, gateway events, wallet transactions |

### 18.4 Schema gaps and open points

| # | Gap | Effect on the API | Suggested fix |
|---|---|---|---|
| 1 | `payment.payment.order_id` is `NOT NULL`. | A wallet top-up by card is not possible. The wallet is credited only by refunds and staff adjustments (WA3). | Allow a payment purpose (`ORDER`, `TOPUP`) and a nullable `order_id` in a later release. |
| 2 | `review.review.order_id` is nullable. | A member who never bought the book can still review. The review is marked `verifiedPurchase=false`. | Product decision: keep, or reject unverified reviews. |
| 3 | `review.review_moderation.decision` allows only `APPROVED` and `REJECTED`. | A removal (RV11) is stored as `REJECTED`. | Add `REMOVED` to the check constraint. |
| 4 | COD depends on a store-policy flag. | PY1 and PY2 return `PAYMENT_METHOD_NOT_ALLOWED` when it is off. | None. |
| 5 | Store, catalog (sales catalog) and store-policy management have no API here. | They are read-only inputs for the other domains. | Add a Store domain in the next design round (stores, sales catalogs, store policies). |
| 6 | The schema has no stock quantity. Availability is a status (`IN_STOCK`, `OUT_OF_STOCK`, ...). | `CHECKOUT_STOCK_UNAVAILABLE` is based on the status only. There is no reservation. | Add inventory later if overselling must be prevented. |
| 7 | There is no table for notification preferences. | The notification context has no API here. | Out of scope for this design. |

### 18.5 Endpoint count

| Domain | Section | Endpoints |
|---|---|---|
| Authentication | 3 | 9 |
| Users | 4 | 20 |
| Authors | 5 | 9 |
| Publishers | 6 | 6 |
| Categories | 7 | 6 |
| Books (with reference data) | 8 | 18 |
| Search | 9 | 3 |
| Wishlist | 10 | 5 |
| Cart | 11 | 8 |
| Orders (checkout 10, orders 5, returns 7) | 12 | 22 |
| Payments (payments 7, refunds 3) and wallet 3 | 13 | 13 |
| Shipping (customer 9, operations 8, configuration 17) | 14 | 34 |
| Reviews | 15 | 12 |
| Coupons (11) and gift points (3) | 16 | 14 |
| Recommendations | 17 | 10 |
| **Total** | | **189** |
