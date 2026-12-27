package com.bookworm.platform.web;

import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.bookworm.common.security.CallerPrincipal;
import com.bookworm.platform.security.CallerAuthentication;
import com.bookworm.platform.security.JwtFilter;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.core.MethodParameter;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

/**
 * Resolves {@link CallerPrincipal} controller parameters from the security context, which {@link JwtFilter} fills.
 * See {@link Caller}.
 */
@Component
public class CallerArgumentResolver implements HandlerMethodArgumentResolver {

    static final String STORE_HEADER = "X-Store-Id";

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return CallerPrincipal.class.equals(parameter.getParameterType());
    }

    @Override
    public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mav, NativeWebRequest webRequest,
                                  WebDataBinderFactory binderFactory) {
        Caller annotation = parameter.getParameterAnnotation(Caller.class);
        Caller.Mode mode = annotation == null ? Caller.Mode.MEMBER : annotation.value();
        HttpServletRequest request = webRequest.getNativeRequest(HttpServletRequest.class);

        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        CallerPrincipal base = authentication instanceof CallerAuthentication caller ? caller.getPrincipal() : null;
        if (base == null) {
            // A rejected token is an error even where the endpoint would accept an anonymous caller.
            Object rejected = request.getAttribute(JwtFilter.FAILURE_ATTRIBUTE);
            if (rejected instanceof ErrorCode code) {
                throw new DomainException(code);
            }
            if (mode == Caller.Mode.OPTIONAL) {
                return null;
            }
            throw new DomainException(ErrorCode.UNAUTHENTICATED);
        }
        if (mode == Caller.Mode.MEMBER && !base.isMember()) {
            throw new DomainException(ErrorCode.UNAUTHENTICATED);
        }
        UUID storeId = storeId(request.getHeader(STORE_HEADER));
        return storeId == null ? base
                : new CallerPrincipal(base.kind(), base.memberId(), base.guestSessionId(), base.roles(), storeId);
    }

    private static UUID storeId(String header) {
        if (header == null || header.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(header.trim());
        } catch (IllegalArgumentException e) {
            throw DomainException.of(ErrorCode.VALIDATION_FAILED, STORE_HEADER + " must be a UUID");
        }
    }
}
