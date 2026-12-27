package com.bookworm.platform.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.platform.security.CallerAuthentication;
import com.bookworm.platform.security.JwtFilter;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.ServletWebRequest;

class CallerArgumentResolverTest {

    private final CallerArgumentResolver resolver = new CallerArgumentResolver();
    private final MockHttpServletRequest request = new MockHttpServletRequest();

    @SuppressWarnings("unused")
    static class Handlers {
        void member(@Caller CallerPrincipal caller) {
        }

        void memberOrGuest(@Caller(Caller.Mode.MEMBER_OR_GUEST) CallerPrincipal caller) {
        }

        void optional(@Caller(Caller.Mode.OPTIONAL) CallerPrincipal caller) {
        }

        void other(String value) {
        }
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
    }

    @Test
    void supportsOnlyCallerPrincipalParameters() {
        assertThat(resolver.supportsParameter(param("member"))).isTrue();
        assertThat(resolver.supportsParameter(param("other"))).isFalse();
    }

    @Test
    void memberModeReturnsTheAuthenticatedMember() {
        CallerPrincipal member = signIn(CallerPrincipal.member(UUID.randomUUID(), List.of("SUPPORT"), null));

        assertThat(resolve("member")).isEqualTo(member);
    }

    @Test
    void memberModeRejectsAGuest() {
        signIn(CallerPrincipal.guest(UUID.randomUUID(), null));

        assertThatThrownBy(() -> resolve("member")).isInstanceOfSatisfying(DomainException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.UNAUTHENTICATED));
    }

    @Test
    void memberOrGuestModeAcceptsAGuest() {
        CallerPrincipal guest = signIn(CallerPrincipal.guest(UUID.randomUUID(), null));

        assertThat(resolve("memberOrGuest")).isEqualTo(guest);
    }

    @Test
    void anonymousCallerIsUnauthenticatedExceptWhereOptional() {
        assertThatThrownBy(() -> resolve("member")).isInstanceOfSatisfying(DomainException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.UNAUTHENTICATED));
        assertThatThrownBy(() -> resolve("memberOrGuest")).isInstanceOf(DomainException.class);
        assertThat(resolve("optional")).isNull();
    }

    @Test
    void aRejectedTokenFailsEvenWhereAnonymousIsAllowed() {
        request.setAttribute(JwtFilter.FAILURE_ATTRIBUTE, ErrorCode.UNAUTHENTICATED);

        assertThatThrownBy(() -> resolve("optional")).isInstanceOfSatisfying(DomainException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.UNAUTHENTICATED));
    }

    @Test
    void storeHeaderScopesTheCaller() {
        UUID storeId = UUID.randomUUID();
        CallerPrincipal member = signIn(CallerPrincipal.member(UUID.randomUUID(), List.of("STORE_ADMIN"), null));
        request.addHeader("X-Store-Id", " " + storeId + " ");

        CallerPrincipal scoped = (CallerPrincipal) resolve("member");

        assertThat(scoped.storeId()).isEqualTo(storeId);
        assertThat(scoped.memberId()).isEqualTo(member.memberId());
        assertThat(scoped.roles()).isEqualTo(member.roles());
    }

    @Test
    void storeHeaderMustBeAUuid() {
        signIn(CallerPrincipal.member(UUID.randomUUID(), List.of(), null));
        request.addHeader("X-Store-Id", "not-a-uuid");

        assertThatThrownBy(() -> resolve("member")).isInstanceOfSatisfying(DomainException.class,
                e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_FAILED));
    }

    private Object resolve(String handler) {
        return resolver.resolveArgument(param(handler), null, new ServletWebRequest(request), null);
    }

    private static CallerPrincipal signIn(CallerPrincipal caller) {
        SecurityContextHolder.getContext().setAuthentication(new CallerAuthentication(caller));
        return caller;
    }

    private static MethodParameter param(String handler) {
        for (var method : Handlers.class.getDeclaredMethods()) {
            if (method.getName().equals(handler)) {
                return new MethodParameter(method, 0);
            }
        }
        throw new IllegalArgumentException(handler);
    }
}
