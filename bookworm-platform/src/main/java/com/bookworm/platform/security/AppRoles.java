package com.bookworm.platform.security;

import com.bookworm.common.security.CallerPrincipal;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

/**
 * The three roles the URL rules are written against, and how a caller maps onto them.
 *
 * <ul>
 *   <li>{@link #GUEST}: a caller with a valid guest token.</li>
 *   <li>{@link #CUSTOMER}: every signed-in member. Staff are members too, so they hold it as well.</li>
 *   <li>{@link #ADMIN}: a member who holds at least one staff role ({@link #STAFF_ROLES}).</li>
 * </ul>
 *
 * <p>The fine-grained staff roles stay available as {@code ROLE_<code>} authorities. The controllers still check
 * the exact role an operation needs; the URL rules are the coarse first gate.
 */
public final class AppRoles {

    public static final String GUEST = "GUEST";
    public static final String CUSTOMER = "CUSTOMER";
    public static final String ADMIN = "ADMIN";

    public static final Set<String> STAFF_ROLES =
            Set.of("STORE_ADMIN", "CATALOG_MANAGER", "SUPPORT", "MODERATOR", "PLATFORM_ADMIN");

    private AppRoles() {
    }

    public static List<GrantedAuthority> authoritiesOf(CallerPrincipal caller) {
        Set<String> roles = new LinkedHashSet<>();
        if (caller.isGuest()) {
            roles.add(GUEST);
        } else {
            roles.add(CUSTOMER);
            roles.addAll(caller.roles());
            if (caller.isSystem() || caller.roles().stream().anyMatch(STAFF_ROLES::contains)) {
                roles.add(ADMIN);
            }
        }
        return roles.stream().<GrantedAuthority>map(r -> new SimpleGrantedAuthority("ROLE_" + r)).toList();
    }
}
