package com.bookworm.platform.web;

import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;

/**
 * Webhook controllers read the body as text, because the signature covers the exact bytes, and then parse it here.
 * Unknown properties are expected, so this does not use the strict mapper of the MVC layer.
 */
public final class WebhookBodies {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private WebhookBodies() {
    }

    /** @throws DomainException MALFORMED_REQUEST when the body is not a JSON object */
    public static Map<String, Object> toMap(String rawBody) {
        try {
            Map<String, Object> payload = MAPPER.readValue(rawBody, new TypeReference<>() {
            });
            if (payload == null) {
                throw new DomainException(ErrorCode.MALFORMED_REQUEST);
            }
            return payload;
        } catch (JsonProcessingException | IllegalArgumentException e) {
            throw new DomainException(ErrorCode.MALFORMED_REQUEST);
        }
    }
}
