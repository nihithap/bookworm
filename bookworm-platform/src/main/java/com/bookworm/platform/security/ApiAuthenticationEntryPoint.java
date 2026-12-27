package com.bookworm.platform.security;

import com.bookworm.common.error.ErrorCode;
import com.bookworm.platform.web.ProblemResponseWriter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.stereotype.Component;

/** 401 for a request that needs credentials and has none, or whose credentials {@link JwtFilter} rejected. */
@Component
@RequiredArgsConstructor
public class ApiAuthenticationEntryPoint implements AuthenticationEntryPoint {

    private final ProblemResponseWriter writer;

    @Override
    public void commence(HttpServletRequest request, HttpServletResponse response, AuthenticationException exception)
            throws IOException {
        Object failure = request.getAttribute(JwtFilter.FAILURE_ATTRIBUTE);
        writer.write(request, response, failure instanceof ErrorCode code ? code : ErrorCode.UNAUTHENTICATED);
    }
}
