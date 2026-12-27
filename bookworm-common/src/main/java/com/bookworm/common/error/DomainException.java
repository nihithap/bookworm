package com.bookworm.common.error;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The only exception that domain and application code throws on purpose. The web layer maps it to a
 * problem response with {@link ErrorCode#status()}; {@link #meta()} becomes the {@code details} /
 * extension members of that response.
 *
 * <p>It is unchecked. A service method that throws it rolls its transaction back, except where the
 * method opts out with {@code noRollbackFor} (failed-login counters).
 */
public class DomainException extends RuntimeException {

    private final ErrorCode code;
    private final Map<String, Object> meta;

    public DomainException(ErrorCode code) {
        this(code, code.defaultMessage(), Map.of());
    }

    public DomainException(ErrorCode code, String message) {
        this(code, message, Map.of());
    }

    public DomainException(ErrorCode code, String message, Map<String, Object> meta) {
        super(message);
        this.code = code;
        this.meta = Map.copyOf(meta);
    }

    public ErrorCode code() {
        return code;
    }

    public Map<String, Object> meta() {
        return meta;
    }

    /** {@code RESOURCE_NOT_FOUND} with the name of the missing thing in the message. */
    public static DomainException notFound(String what) {
        return new DomainException(ErrorCode.RESOURCE_NOT_FOUND, what + " not found");
    }

    /** A code with one detail entry, for example the existing id on a duplicate. */
    public static DomainException of(ErrorCode code, String key, Object value) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put(key, value);
        return new DomainException(code, code.defaultMessage(), m);
    }

    public static DomainException of(ErrorCode code, String message) {
        return new DomainException(code, message);
    }
}
