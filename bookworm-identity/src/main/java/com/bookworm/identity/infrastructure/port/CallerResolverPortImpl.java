package com.bookworm.identity.infrastructure.port;

import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.contracts.port.IdentityPorts.CallerResolverPort;
import com.bookworm.identity.application.service.AuthenticationService;
import com.bookworm.identity.infrastructure.security.JwtProvider;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Builds the caller of a request from an access token ({@link JwtProvider}) or a guest token (looked up). */
@Component
@RequiredArgsConstructor
public class CallerResolverPortImpl implements CallerResolverPort {

    private final JwtProvider jwt;
    private final AuthenticationService authentication;

    @Override
    public CallerPrincipal fromAccessToken(String token) {
        JwtProvider.Claims claims = jwt.parse(token);
        return CallerPrincipal.member(claims.memberId(), claims.roles(), null);
    }

    @Override
    public CallerPrincipal fromGuestToken(String token) {
        return authentication.authenticateGuest(token);
    }
}
