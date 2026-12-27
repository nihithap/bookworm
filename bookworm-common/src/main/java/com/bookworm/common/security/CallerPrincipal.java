package com.bookworm.common.security;

import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import java.util.Collection;
import java.util.Set;
import java.util.UUID;

/**
 * Who is calling a service. The web layer builds it from the access token or the guest token; jobs and
 * event listeners use {@link #system()}. Services never read Spring Security directly.
 *
 * @param kind           MEMBER, GUEST or SYSTEM
 * @param memberId       set for MEMBER
 * @param guestSessionId set for GUEST
 * @param roles          role codes such as SUPPORT, CATALOG_MANAGER, MODERATOR
 * @param storeId        store the caller acts in (nullable)
 */
public record CallerPrincipal(Kind kind, UUID memberId, UUID guestSessionId, Set<String> roles, UUID storeId) {

    /** Fixed actor id used for system work. Matches the auditor the persistence config returns. */
    public static final UUID SYSTEM_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");

    public enum Kind { MEMBER, GUEST, SYSTEM }

    public CallerPrincipal {
        roles = roles == null ? Set.of() : Set.copyOf(roles);
    }

    public static CallerPrincipal member(UUID memberId, Collection<String> roles, UUID storeId) {
        return new CallerPrincipal(Kind.MEMBER, memberId, null, Set.copyOf(roles), storeId);
    }

    public static CallerPrincipal guest(UUID guestSessionId, UUID storeId) {
        return new CallerPrincipal(Kind.GUEST, null, guestSessionId, Set.of(), storeId);
    }

    public static CallerPrincipal system() {
        return new CallerPrincipal(Kind.SYSTEM, SYSTEM_ID, null, Set.of("PLATFORM_ADMIN"), null);
    }

    public boolean isMember() {
        return kind == Kind.MEMBER;
    }

    public boolean isGuest() {
        return kind == Kind.GUEST;
    }

    public boolean isSystem() {
        return kind == Kind.SYSTEM;
    }

    public boolean hasRole(String role) {
        return roles.contains(role);
    }

    public boolean hasAnyRole(String... wanted) {
        for (String r : wanted) {
            if (roles.contains(r)) {
                return true;
            }
        }
        return false;
    }

    /** Member id of a signed-in caller, or 401. */
    public UUID requireMember() {
        if (memberId == null || kind == Kind.GUEST) {
            throw new DomainException(ErrorCode.UNAUTHENTICATED);
        }
        return memberId;
    }

    /** Requires one of the roles (SYSTEM always passes), or 403. */
    public void requireAnyRole(String... wanted) {
        if (!isSystem() && !hasAnyRole(wanted)) {
            throw new DomainException(ErrorCode.FORBIDDEN);
        }
    }

    /** Short id for log lines. No email, name or phone. */
    public String logId() {
        return switch (kind) {
            case MEMBER -> "member:" + memberId;
            case GUEST -> "guest:" + guestSessionId;
            case SYSTEM -> "system";
        };
    }
}
