package com.bookworm.platform.security;

import com.bookworm.common.security.CallerPrincipal;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.AuditorAware;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Fills {@code created_by} and {@code updated_by}: the signed-in member, or the system actor for guests, anonymous
 * callers and background work.
 */
@Component
public class SecurityAuditorAware implements AuditorAware<UUID> {

    @Override
    public Optional<UUID> getCurrentAuditor() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof CallerAuthentication caller && caller.getPrincipal().memberId() != null) {
            return Optional.of(caller.getPrincipal().memberId());
        }
        return Optional.of(CallerPrincipal.SYSTEM_ID);
    }
}
