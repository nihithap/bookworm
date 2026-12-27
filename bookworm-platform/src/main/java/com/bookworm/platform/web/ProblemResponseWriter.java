package com.bookworm.platform.web;

import com.bookworm.common.error.ErrorCode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

/**
 * Writes a problem response outside Spring MVC, for failures that happen in the servlet filter chain (401 and 403)
 * where {@code ApiExceptionHandler} does not run.
 */
@Component
@RequiredArgsConstructor
public class ProblemResponseWriter {

    private final ObjectMapper mapper;

    public void write(HttpServletRequest request, HttpServletResponse response, ErrorCode code) throws IOException {
        String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
        var problem = Problems.create(HttpStatus.valueOf(code.status()), code.name(), code.defaultMessage(),
                request.getRequestURI(), correlationId == null ? UUID.randomUUID().toString() : correlationId, List.of());
        response.setStatus(code.status());
        response.setContentType(Problems.MEDIA_TYPE.toString());
        if (code.status() == HttpStatus.UNAUTHORIZED.value()) {
            response.setHeader(HttpHeaders.WWW_AUTHENTICATE, Problems.CHALLENGE);
        }
        mapper.writeValue(response.getOutputStream(), problem);
    }
}
