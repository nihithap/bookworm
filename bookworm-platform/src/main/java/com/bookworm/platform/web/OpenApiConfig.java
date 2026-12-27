package com.bookworm.platform.web;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Paths;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import io.swagger.v3.oas.models.tags.Tag;
import java.util.List;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Document-level part of the generated OpenAPI description: info, servers, security schemes and tags, as in
 * {@code openapi.yaml}. The controllers carry the operations. They are mapped under {@value #BASE_PATH}; the
 * description lists that prefix once, in the server URLs, so it is removed from the paths.
 */
@Configuration
public class OpenApiConfig {

    static final String BASE_PATH = "/api/v1";

    @Bean
    OpenAPI bookWormOpenApi() {
        return new OpenAPI()
                .info(new Info().title("Book Worm Online Bookstore API").version("1.0.0")
                        .description("""
                        REST API of the Book Worm online bookstore: browse and search books, manage a cart and wishlist, check out, pay, ship and review.

                        **Conventions**
                        - Base path `/api/v1`. JSON with camelCase fields. Ids are UUIDs. Dates are ISO-8601 UTC.
                        - Money is `{ "amount": "399.00", "currency": "INR" }`. The amount is a decimal string with 2 decimals, never a float.
                        - **Authentication:** `Authorization: Bearer <JWT>` for members. Guests send `X-Guest-Token`. Operations marked *Public* need neither.
                        - **Pagination:** `page` (0-based), `size` (default 20, maximum 100) and `sort=field,asc|desc`. Lists return `{content, page, size, totalElements, totalPages}`.
                        - **Optimistic locking:** mutable resources return `version` and an `ETag`. `PUT`, `PATCH`, `DELETE` and action calls send `If-Match`. Missing: 428. Stale: 409 `VERSION_CONFLICT`.
                        - **Idempotency:** place order, payment initiation, refunds and wallet adjustments require `Idempotency-Key`.
                        - **Errors:** every non-2xx response is a Problem Details document (RFC 9457, `application/problem+json`) with a stable `code`.
                        - Unknown JSON properties in request bodies are rejected with `VALIDATION_FAILED`.
                        - `X-Correlation-Id` is accepted and always echoed. `Accept-Language` selects the language of error messages.

                        Users, coupon and gift-point administration and recommendation endpoints are not part of this specification.
                        """))
                .servers(List.of(new Server().url("https://api.bookworm.example.com/api/v1").description("Production (placeholder host)"), new Server().url("http://localhost:8080/api/v1").description("Local development")))
                .components(new Components()
                        .addSecuritySchemes("bearerAuth", new SecurityScheme().type(SecurityScheme.Type.HTTP).scheme("bearer").bearerFormat("JWT").description("Short-lived access token from `login` or `refreshToken`. Send `Authorization: Bearer <token>`."))
                        .addSecuritySchemes("guestToken", new SecurityScheme().type(SecurityScheme.Type.APIKEY).in(SecurityScheme.In.HEADER).name("X-Guest-Token").description("Guest session token from `createGuestSession`. Lets a guest browse and use the cart."))
                        .addSecuritySchemes("webhookSignature", new SecurityScheme().type(SecurityScheme.Type.APIKEY).in(SecurityScheme.In.HEADER).name("X-Signature").description("Provider signature over the raw body. Verified against the gateway or carrier secret.")))
                .tags(List.of(
                        new Tag().name("Authentication").description("Guest sessions, registration, e-mail verification, login, token refresh, logout and password reset."),
                        new Tag().name("Authors").description("Author catalogue and the member's followed authors (\"My Writers\")."),
                        new Tag().name("Publishers").description("Publisher catalogue."),
                        new Tag().name("Categories").description("Genre tree shown in the left menu."),
                        new Tag().name("Books").description("Books, editions, prices and reference data (languages, formats, currencies)."),
                        new Tag().name("Search").description("Full-text search, suggestions and filter options."),
                        new Tag().name("Wishlist").description("Member wishlist (\"My Wishlist\")."),
                        new Tag().name("Cart").description("Guest and member shopping cart (header cart badge)."),
                        new Tag().name("Checkout").description("Checkout sessions: address, shipping method, coupon, gift points and place order."),
                        new Tag().name("Orders").description("Order history (\"My Orders\"), modification, cancellation and timeline."),
                        new Tag().name("Returns").description("Return requests, approval and return reasons."),
                        new Tag().name("Payments").description("Payment methods, payment initiation and confirmation, gateway webhook."),
                        new Tag().name("Refunds").description("Refunds against captured payments."),
                        new Tag().name("Wallet").description("Member wallet balance, transactions and staff adjustments."),
                        new Tag().name("Shipping Rates").description("Shipping methods, rate quotes and delivery estimates."),
                        new Tag().name("Shipments").description("Order shipments, tracking, hand-over and carrier webhook."),
                        new Tag().name("Return Shipments").description("Return pickup scheduling and receipt."),
                        new Tag().name("Digital Entitlements").description("eBook library, signed downloads and revocation."),
                        new Tag().name("Carriers").description("Carrier administration."),
                        new Tag().name("Shipping Zones").description("Shipping zones and their postal areas."),
                        new Tag().name("Rate Cards").description("Store rate cards and weight-band rate rules."),
                        new Tag().name("Reviews").description("Book reviews and ratings."),
                        new Tag().name("Review Moderation").description("Moderation queue and decisions.")));
    }

    @Bean
    OpenApiCustomizer stripBasePath() {
        return openApi -> {
            Paths stripped = new Paths();
            openApi.getPaths().forEach((path, item) ->
                    stripped.addPathItem(path.startsWith(BASE_PATH) ? path.substring(BASE_PATH.length()) : path, item));
            openApi.setPaths(stripped);
        };
    }
}
