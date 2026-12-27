package com.bookworm.platform.security;

import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.contracts.port.IdentityPorts.CallerResolverPort;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * Authenticates a request from {@code Authorization: Bearer <jwt>} or, for guests, {@code X-Guest-Token}.
 *
 * <p>The filter never answers a request itself. A valid token puts a {@link CallerAuthentication} in the security
 * context. A missing token leaves the request anonymous. A bad token also leaves it anonymous and records the reason
 * in the {@link #FAILURE_ATTRIBUTE} request attribute: public endpoints still work (a client may send a stale token to
 * {@code /auth/token/refresh}), and the protected ones answer 401 with that reason.
 *
 * <p>It is created by {@link SecurityConfig} and is not a bean, so the servlet container does not run it a second
 * time outside the security chain.
 */
@Slf4j
public class JwtFilter extends OncePerRequestFilter {

    /** Request attribute that holds the {@link ErrorCode} of a rejected token. */
    public static final String FAILURE_ATTRIBUTE = JwtFilter.class.getName() + ".FAILURE";

    static final String GUEST_HEADER = "X-Guest-Token";
    private static final String BEARER = "Bearer ";

    private final CallerResolverPort resolver;

    public JwtFilter(CallerResolverPort resolver) {
        this.resolver = resolver;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        try {
            CallerPrincipal caller = resolve(request);
            if (caller != null) {
                SecurityContextHolder.getContext().setAuthentication(new CallerAuthentication(caller));
            }
        } catch (DomainException e) {
            log.debug("Credentials rejected: {}", e.code());
            SecurityContextHolder.clearContext();
            request.setAttribute(FAILURE_ATTRIBUTE, e.code());
        }
        chain.doFilter(request, response);
    }

    private CallerPrincipal resolve(HttpServletRequest request) {
        String authorization = request.getHeader("Authorization");
        if (authorization != null) {
            if (!authorization.regionMatches(true, 0, BEARER, 0, BEARER.length())) {
                throw new DomainException(ErrorCode.UNAUTHENTICATED);
            }
            return resolver.fromAccessToken(authorization.substring(BEARER.length()).trim());
        }
        String guestToken = request.getHeader(GUEST_HEADER);
        if (guestToken != null && !guestToken.isBlank()) {
            return resolver.fromGuestToken(guestToken.trim());
        }
        return null;
    }
}
