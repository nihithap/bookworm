package com.bookworm.platform.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.contracts.port.IdentityPorts.CallerResolverPort;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

@ExtendWith(MockitoExtension.class)
class JwtFilterTest {

    @Mock
    CallerResolverPort resolver;

    JwtFilter filter;
    MockHttpServletRequest request = new MockHttpServletRequest();
    MockHttpServletResponse response = new MockHttpServletResponse();
    MockFilterChain chain = new MockFilterChain();

    @BeforeEach
    void setUp() {
        filter = new JwtFilter(resolver);
        SecurityContextHolder.clearContext();
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void bearerTokenAuthenticatesTheCaller() throws Exception {
        CallerPrincipal member = CallerPrincipal.member(UUID.randomUUID(), List.of("SUPPORT"), null);
        when(resolver.fromAccessToken("abc.def")).thenReturn(member);
        request.addHeader("Authorization", "Bearer  abc.def ");

        filter.doFilter(request, response, chain);

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        assertThat(authentication).isInstanceOf(CallerAuthentication.class);
        assertThat(authentication.getPrincipal()).isEqualTo(member);
        assertThat(authentication.getAuthorities()).extracting(Object::toString)
                .contains("ROLE_CUSTOMER", "ROLE_SUPPORT", "ROLE_ADMIN");
        assertThat(chain.getRequest()).isSameAs(request);
    }

    @Test
    void bearerSchemeIsCaseInsensitive() throws Exception {
        when(resolver.fromAccessToken("tok")).thenReturn(CallerPrincipal.member(UUID.randomUUID(), List.of(), null));
        request.addHeader("Authorization", "bearer tok");

        filter.doFilter(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNotNull();
    }

    @Test
    void guestTokenAuthenticatesAGuest() throws Exception {
        CallerPrincipal guest = CallerPrincipal.guest(UUID.randomUUID(), null);
        when(resolver.fromGuestToken("g-1")).thenReturn(guest);
        request.addHeader("X-Guest-Token", " g-1 ");

        filter.doFilter(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication().getPrincipal()).isEqualTo(guest);
    }

    @Test
    void bearerWinsOverGuestToken() throws Exception {
        when(resolver.fromAccessToken("tok")).thenReturn(CallerPrincipal.member(UUID.randomUUID(), List.of(), null));
        request.addHeader("Authorization", "Bearer tok");
        request.addHeader("X-Guest-Token", "g-1");

        filter.doFilter(request, response, chain);

        verify(resolver, never()).fromGuestToken(anyString());
    }

    @Test
    void noCredentialsLeavesTheRequestAnonymous() throws Exception {
        filter.doFilter(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(request.getAttribute(JwtFilter.FAILURE_ATTRIBUTE)).isNull();
        assertThat(chain.getRequest()).isSameAs(request);
        verifyNoInteractions(resolver);
    }

    @Test
    void blankGuestTokenIsIgnored() throws Exception {
        request.addHeader("X-Guest-Token", "   ");

        filter.doFilter(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        verifyNoInteractions(resolver);
    }

    @Test
    void rejectedTokenIsRecordedAndTheChainStillRuns() throws Exception {
        when(resolver.fromAccessToken("bad")).thenThrow(new DomainException(ErrorCode.UNAUTHENTICATED));
        request.addHeader("Authorization", "Bearer bad");

        filter.doFilter(request, response, chain);

        assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();
        assertThat(request.getAttribute(JwtFilter.FAILURE_ATTRIBUTE)).isEqualTo(ErrorCode.UNAUTHENTICATED);
        assertThat(chain.getRequest()).isSameAs(request);
    }

    @Test
    void nonBearerSchemeIsRejectedWithoutCallingTheResolver() throws Exception {
        request.addHeader("Authorization", "Basic dXNlcjpwdw==");

        filter.doFilter(request, response, chain);

        assertThat(request.getAttribute(JwtFilter.FAILURE_ATTRIBUTE)).isEqualTo(ErrorCode.UNAUTHENTICATED);
        verifyNoInteractions(resolver);
    }
}
