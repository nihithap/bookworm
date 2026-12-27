package com.bookworm.platform.security;

import com.bookworm.common.security.CallerPrincipal;
import org.springframework.security.authentication.AbstractAuthenticationToken;

/** The authenticated caller of a request. Created by {@link JwtFilter}; the controllers read the principal. */
public class CallerAuthentication extends AbstractAuthenticationToken {

    private final CallerPrincipal principal;

    public CallerAuthentication(CallerPrincipal principal) {
        super(AppRoles.authoritiesOf(principal));
        this.principal = principal;
        setAuthenticated(true);
    }

    @Override
    public CallerPrincipal getPrincipal() {
        return principal;
    }

    @Override
    public Object getCredentials() {
        return null;
    }

    @Override
    public String getName() {
        return principal.logId();
    }
}
