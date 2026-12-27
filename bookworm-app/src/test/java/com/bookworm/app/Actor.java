package com.bookworm.app;

import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.platform.security.CallerAuthentication;
import java.util.List;
import java.util.UUID;
import org.springframework.security.core.context.SecurityContextHolder;

/** Sets the signed-in member of the current thread, which JPA auditing records in {@code created_by}/{@code updated_by}. */
final class Actor {

    static final UUID DEFAULT = UUID.fromString("11111111-1111-1111-1111-111111111111");

    private Actor() {
    }

    static void act(UUID memberId) {
        SecurityContextHolder.getContext()
                .setAuthentication(new CallerAuthentication(CallerPrincipal.member(memberId, List.of("CUSTOMER"), null)));
    }

    static void clear() {
        SecurityContextHolder.clearContext();
    }
}
