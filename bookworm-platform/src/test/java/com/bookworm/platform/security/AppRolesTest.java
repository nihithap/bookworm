package com.bookworm.platform.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.bookworm.common.security.CallerPrincipal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;

class AppRolesTest {

    @Test
    void guestIsOnlyGuest() {
        assertThat(names(CallerPrincipal.guest(UUID.randomUUID(), null))).containsExactly("ROLE_GUEST");
    }

    @Test
    void memberWithoutStaffRoleIsOnlyCustomer() {
        CallerPrincipal member = CallerPrincipal.member(UUID.randomUUID(), List.of("CUSTOMER"), null);

        assertThat(names(member)).containsExactlyInAnyOrder("ROLE_CUSTOMER");
    }

    @Test
    void memberWithNoRolesIsCustomer() {
        CallerPrincipal member = CallerPrincipal.member(UUID.randomUUID(), List.of(), null);

        assertThat(names(member)).containsExactly("ROLE_CUSTOMER");
    }

    @Test
    void anyStaffRoleAddsAdminAndKeepsTheFineGrainedRole() {
        for (String staff : AppRoles.STAFF_ROLES) {
            CallerPrincipal member = CallerPrincipal.member(UUID.randomUUID(), List.of(staff), null);

            assertThat(names(member)).containsExactlyInAnyOrder("ROLE_CUSTOMER", "ROLE_" + staff, "ROLE_ADMIN");
        }
    }

    @Test
    void systemCallerIsAdmin() {
        assertThat(names(CallerPrincipal.system())).contains("ROLE_CUSTOMER", "ROLE_ADMIN", "ROLE_PLATFORM_ADMIN");
    }

    private static List<String> names(CallerPrincipal caller) {
        return AppRoles.authoritiesOf(caller).stream().map(GrantedAuthority::getAuthority).toList();
    }
}
