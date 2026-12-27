package com.bookworm.platform.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.bookworm.common.security.CallerPrincipal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;

class SecurityAuditorAwareTest {

    private final SecurityAuditorAware auditor = new SecurityAuditorAware();

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void signedInMemberIsTheAuditor() {
        UUID memberId = UUID.randomUUID();
        SecurityContextHolder.getContext()
                .setAuthentication(new CallerAuthentication(CallerPrincipal.member(memberId, List.of(), null)));

        assertThat(auditor.getCurrentAuditor()).contains(memberId);
    }

    @Test
    void guestFallsBackToTheSystemActor() {
        SecurityContextHolder.getContext()
                .setAuthentication(new CallerAuthentication(CallerPrincipal.guest(UUID.randomUUID(), null)));

        assertThat(auditor.getCurrentAuditor()).contains(CallerPrincipal.SYSTEM_ID);
    }

    @Test
    void anonymousAndEmptyContextsUseTheSystemActor() {
        assertThat(auditor.getCurrentAuditor()).contains(CallerPrincipal.SYSTEM_ID);

        SecurityContextHolder.getContext().setAuthentication(
                new AnonymousAuthenticationToken("key", "anonymous", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));

        assertThat(auditor.getCurrentAuditor()).contains(CallerPrincipal.SYSTEM_ID);
    }
}
