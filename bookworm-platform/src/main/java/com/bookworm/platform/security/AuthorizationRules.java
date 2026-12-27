package com.bookworm.platform.security;

import static com.bookworm.platform.security.AppRoles.ADMIN;
import static com.bookworm.platform.security.AppRoles.CUSTOMER;
import static com.bookworm.platform.security.AppRoles.GUEST;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.PATCH;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;

import jakarta.servlet.DispatcherType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;

/**
 * URL authorization rules. The first matching rule wins, so specific rules come before the general ones.
 *
 * <p>They are the coarse gate: public, guest, member, or staff. The controllers still check which staff role an
 * operation needs and whether the caller owns the resource.
 */
final class AuthorizationRules {

    private static final String API = "/api/v1";

    private static final String[] CATALOG = {API + "/authors/**", API + "/publishers/**", API + "/categories/**",
            API + "/books/**"};
    private static final String[] PUBLIC_READS = {API + "/authors/**", API + "/publishers/**", API + "/categories/**",
            API + "/books/**", API + "/reference/**", API + "/search/**", API + "/return-reasons",
            API + "/shipping/methods", API + "/shipping/delivery-estimates", API + "/reviews/*"};
    private static final String[] STAFF_ONLY = {API + "/carriers/**", API + "/shipping-zones/**",
            API + "/rate-cards/**", API + "/moderation/**"};

    private AuthorizationRules() {
    }

    static void apply(AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry rules) {
        rules
                // Error dispatches carry the response the filters already decided on.
                .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                .requestMatchers("/actuator/health", "/actuator/health/**", "/v3/api-docs", "/v3/api-docs/**",
                        "/swagger-ui.html", "/swagger-ui/**").permitAll()

                // Authentication: everything is public except logout.
                .requestMatchers(POST, API + "/auth/logout").hasRole(CUSTOMER)
                .requestMatchers(POST, API + "/auth/**").permitAll()

                // Provider callbacks are authenticated by their signature, which the services verify.
                .requestMatchers(POST, API + "/payments/webhooks/*", API + "/shipping/webhooks/*").permitAll()

                // Staff operations that are reads, or that sit under a path whose other methods are member operations.
                .requestMatchers(GET, API + "/books/*/editions/*/prices").hasRole(ADMIN)
                .requestMatchers(POST, API + "/books/*/reviews").hasRole(CUSTOMER)
                .requestMatchers(PUT, API + "/authors/*/follow").hasRole(CUSTOMER)
                .requestMatchers(DELETE, API + "/authors/*/follow").hasRole(CUSTOMER)
                .requestMatchers(POST, CATALOG).hasRole(ADMIN)
                .requestMatchers(PUT, CATALOG).hasRole(ADMIN)
                .requestMatchers(PATCH, CATALOG).hasRole(ADMIN)
                .requestMatchers(DELETE, CATALOG).hasRole(ADMIN)
                .requestMatchers(STAFF_ONLY).hasRole(ADMIN)
                .requestMatchers(POST, API + "/returns/*/approve", API + "/returns/*/reject",
                        API + "/returns/*/shipment", API + "/returns/*/shipment/receive").hasRole(ADMIN)
                .requestMatchers(POST, API + "/payments/*/refunds", API + "/wallet/adjustments",
                        API + "/orders/*/shipments", API + "/shipments/**",
                        API + "/digital-entitlements/*/revoke", API + "/reviews/*/approve",
                        API + "/reviews/*/reject", API + "/reviews/*/remove").hasRole(ADMIN)
                .requestMatchers(GET, API + "/reviews/*/moderation-history").hasRole(ADMIN)

                // Public reads.
                .requestMatchers(GET, PUBLIC_READS).permitAll()

                // Cart and shipping quotes: a guest or a member.
                .requestMatchers(POST, API + "/cart/merge").hasRole(CUSTOMER)
                .requestMatchers(API + "/cart/**", API + "/shipping/rate-quotes").hasAnyRole(GUEST, CUSTOMER)

                // Everything else is for signed-in members.
                .anyRequest().hasRole(CUSTOMER);
    }
}
