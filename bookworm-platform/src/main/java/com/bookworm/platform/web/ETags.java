package com.bookworm.platform.web;

import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;

/** The {@code ETag} and {@code If-Match} headers carry the resource {@code version} as a quoted number. */
public final class ETags {

    private ETags() {
    }

    /** {@code 3} becomes {@code "3"}. */
    public static String of(Number version) {
        return "\"" + version + "\"";
    }

    /**
     * Reads {@code If-Match}. Accepts {@code "3"}, {@code 3} and the weak form {@code W/"3"}.
     *
     * @throws DomainException PRECONDITION_REQUIRED when absent, VALIDATION_FAILED when it is not a version number
     */
    public static Long parseIfMatch(String header) {
        if (header == null || header.isBlank()) {
            throw new DomainException(ErrorCode.PRECONDITION_REQUIRED);
        }
        String v = header.trim();
        if (v.startsWith("W/")) {
            v = v.substring(2);
        }
        if (v.length() >= 2 && v.startsWith("\"") && v.endsWith("\"")) {
            v = v.substring(1, v.length() - 1);
        }
        try {
            return Long.valueOf(v);
        } catch (NumberFormatException e) {
            throw DomainException.of(ErrorCode.VALIDATION_FAILED, "If-Match must be the resource version, for example \"3\"");
        }
    }
}
