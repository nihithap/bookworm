package com.bookworm.platform.security;

import com.bookworm.common.error.ErrorCode;
import com.bookworm.platform.web.ProblemResponseWriter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.stereotype.Component;

/**
 * 403 for a signed-in caller who lacks the role. A guest is not signed in as far as the API is concerned, so a guest
 * who reaches a member-only operation gets 401, as the contract says.
 */
@Component
@RequiredArgsConstructor
public class ApiAccessDeniedHandler implements AccessDeniedHandler {

    private final ProblemResponseWriter writer;

    @Override
    public void handle(HttpServletRequest request, HttpServletResponse response, AccessDeniedException exception)
            throws IOException {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        boolean guest = authentication instanceof CallerAuthentication caller && caller.getPrincipal().isGuest();
        writer.write(request, response, guest ? ErrorCode.UNAUTHENTICATED : ErrorCode.FORBIDDEN);
    }
}
