package com.bookworm.platform.web;

import com.bookworm.api.model.ErrorDetail;
import com.bookworm.common.error.DomainException;
import com.bookworm.common.error.ErrorCode;
import com.fasterxml.jackson.core.JsonParseException;
import com.fasterxml.jackson.databind.JsonMappingException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.web.servlet.resource.NoResourceFoundException;
import org.springframework.beans.TypeMismatchException;

/**
 * Turns every failure into an RFC 9457 problem detail (see {@link Problems}) with the contract's members: {@code timestamp},
 * {@code status}, {@code code}, {@code message}, {@code path}, {@code correlationId} and {@code details[]}.
 *
 * <p>{@link DomainException#meta()} is returned as {@code details[]}: the entry named {@code field} names the field,
 * every other entry is a detail named by its key (for example {@code currentVersion}, {@code reviewId}).
 * Unexpected failures are logged with the correlation id and answered with a generic message.
 */
@Slf4j
@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    // ------------------------------------------------------------------ business and persistence

    @ExceptionHandler(DomainException.class)
    ResponseEntity<Object> domain(DomainException e, WebRequest request) {
        ErrorCode code = e.code();
        List<ErrorDetail> details = new ArrayList<>();
        Object field = e.meta().get("field");
        if (field != null) {
            details.add(new ErrorDetail(field.toString(), code.name(), e.getMessage()));
        }
        e.meta().forEach((key, value) -> {
            if (!"field".equals(key)) {
                if (value instanceof Collection<?> items) {
                    items.forEach(item -> details.add(new ErrorDetail(key, code.name(), String.valueOf(item))));
                } else {
                    details.add(new ErrorDetail(key, code.name(), String.valueOf(value)));
                }
            }
        });
        if (code.status() >= 500) {
            log.error("{} -> {}", code, e.getMessage(), e);
        } else {
            log.debug("{} -> {}", code, e.getMessage());
        }
        return respond(HttpStatus.valueOf(code.status()), code.name(), e.getMessage(), request, details, null);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    ResponseEntity<Object> constraintViolation(ConstraintViolationException e, WebRequest request) {
        List<ErrorDetail> details = new ArrayList<>();
        for (ConstraintViolation<?> v : e.getConstraintViolations()) {
            String path = v.getPropertyPath().toString();
            int dot = path.indexOf('.');
            details.add(new ErrorDetail(dot >= 0 ? path.substring(dot + 1) : path, constraintCode(v), v.getMessage()));
        }
        return respond(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED.name(),
                ErrorCode.VALIDATION_FAILED.defaultMessage(), request, details, null);
    }

    @ExceptionHandler(OptimisticLockingFailureException.class)
    ResponseEntity<Object> optimisticLock(OptimisticLockingFailureException e, WebRequest request) {
        log.warn("Optimistic lock failure on {}", path(request));
        return respond(HttpStatus.CONFLICT, ErrorCode.VERSION_CONFLICT.name(), ErrorCode.VERSION_CONFLICT.defaultMessage(),
                request, List.of(), null);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<Object> dataIntegrity(DataIntegrityViolationException e, WebRequest request) {
        log.warn("Data integrity violation on {}: {}", path(request), e.getMostSpecificCause().getMessage());
        return respond(HttpStatus.CONFLICT, ErrorCode.DATA_CONFLICT.name(), ErrorCode.DATA_CONFLICT.defaultMessage(),
                request, List.of(), null);
    }

    /** Thrown inside a controller (method security); filter-chain failures are answered by the security handlers. */
    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<Object> accessDenied(AccessDeniedException e, WebRequest request) {
        return respond(HttpStatus.FORBIDDEN, ErrorCode.FORBIDDEN.name(), ErrorCode.FORBIDDEN.defaultMessage(), request,
                List.of(), null);
    }

    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<Object> authentication(AuthenticationException e, WebRequest request) {
        return respond(HttpStatus.UNAUTHORIZED, ErrorCode.UNAUTHENTICATED.name(), ErrorCode.UNAUTHENTICATED.defaultMessage(),
                request, List.of(), null);
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Object> unexpected(Exception e, WebRequest request) {
        log.error("Unexpected failure on {} (correlationId {})", path(request), MDC.get(CorrelationIdFilter.MDC_KEY), e);
        return respond(HttpStatus.INTERNAL_SERVER_ERROR, ErrorCode.INTERNAL_ERROR.name(),
                ErrorCode.INTERNAL_ERROR.defaultMessage(), request, List.of(), null);
    }

    // ------------------------------------------------------------------ request binding and validation

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException ex, HttpHeaders headers,
                                                                  HttpStatusCode status, WebRequest request) {
        List<ErrorDetail> details = new ArrayList<>();
        for (FieldError fe : ex.getBindingResult().getFieldErrors()) {
            details.add(new ErrorDetail(fe.getField(), String.valueOf(fe.getCode()), String.valueOf(fe.getDefaultMessage())));
        }
        ex.getBindingResult().getGlobalErrors().forEach(ge -> details.add(
                new ErrorDetail(null, String.valueOf(ge.getCode()), String.valueOf(ge.getDefaultMessage()))));
        return validationFailed(request, details);
    }

    @Override
    protected ResponseEntity<Object> handleHandlerMethodValidationException(HandlerMethodValidationException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        List<ErrorDetail> details = new ArrayList<>();
        ex.getParameterValidationResults().forEach(r -> r.getResolvableErrors().forEach(err -> details.add(
                new ErrorDetail(r.getMethodParameter().getParameterName(), String.valueOf(err.getCodes() == null
                        ? "Invalid" : err.getCodes()[err.getCodes().length - 1]), String.valueOf(err.getDefaultMessage())))));
        return validationFailed(request, details);
    }

    @Override
    protected ResponseEntity<Object> handleHttpMessageNotReadable(HttpMessageNotReadableException ex, HttpHeaders headers,
                                                                  HttpStatusCode status, WebRequest request) {
        Throwable cause = ex.getCause();
        if (cause instanceof JsonParseException || !(cause instanceof JsonMappingException)) {
            return respond(HttpStatus.BAD_REQUEST, ErrorCode.MALFORMED_REQUEST.name(),
                    ErrorCode.MALFORMED_REQUEST.defaultMessage(), request, List.of(), headers);
        }
        JsonMappingException mapping = (JsonMappingException) cause;
        String field = mapping.getPath().isEmpty() ? null : fieldPath(mapping);
        String message = mapping.getOriginalMessage() == null ? "Invalid value" : mapping.getOriginalMessage();
        return validationFailed(request, List.of(new ErrorDetail(field, "InvalidValue", firstLine(message))));
    }

    @Override
    protected ResponseEntity<Object> handleMissingServletRequestParameter(MissingServletRequestParameterException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return validationFailed(request, List.of(new ErrorDetail(ex.getParameterName(), "Required",
                "The parameter is required")));
    }

    /** A missing {@code If-Match} or {@code Idempotency-Key} is 428; other missing headers are plain validation errors. */
    @Override
    protected ResponseEntity<Object> handleServletRequestBindingException(ServletRequestBindingException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        if (ex instanceof MissingRequestHeaderException header) {
            String name = header.getHeaderName();
            if ("If-Match".equalsIgnoreCase(name)) {
                return respond(HttpStatus.PRECONDITION_REQUIRED, ErrorCode.PRECONDITION_REQUIRED.name(),
                        ErrorCode.PRECONDITION_REQUIRED.defaultMessage(), request, List.of(), headers);
            }
            if ("Idempotency-Key".equalsIgnoreCase(name)) {
                return respond(HttpStatus.PRECONDITION_REQUIRED, ErrorCode.PRECONDITION_REQUIRED.name(),
                        "The Idempotency-Key header is required.", request, List.of(), headers);
            }
            return validationFailed(request, List.of(new ErrorDetail(name, "Required", "The header is required")));
        }
        return validationFailed(request, List.of());
    }

    @Override
    protected ResponseEntity<Object> handleTypeMismatch(TypeMismatchException ex, HttpHeaders headers, HttpStatusCode status,
                                                        WebRequest request) {
        String name = ex instanceof MethodArgumentTypeMismatchException m ? m.getName() : ex.getPropertyName();
        return validationFailed(request, List.of(new ErrorDetail(name, "TypeMismatch", "The value is not valid for "
                + (ex.getRequiredType() == null ? "this parameter" : ex.getRequiredType().getSimpleName()))));
    }

    @Override
    protected ResponseEntity<Object> handleHttpMediaTypeNotSupported(HttpMediaTypeNotSupportedException ex,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        return respond(HttpStatus.UNSUPPORTED_MEDIA_TYPE, ErrorCode.UNSUPPORTED_MEDIA_TYPE.name(),
                ErrorCode.UNSUPPORTED_MEDIA_TYPE.defaultMessage(), request, List.of(), headers);
    }

    @Override
    protected ResponseEntity<Object> handleNoResourceFoundException(NoResourceFoundException ex, HttpHeaders headers,
                                                                    HttpStatusCode status, WebRequest request) {
        return respond(HttpStatus.NOT_FOUND, ErrorCode.RESOURCE_NOT_FOUND.name(),
                ErrorCode.RESOURCE_NOT_FOUND.defaultMessage(), request, List.of(), headers);
    }

    /** Remaining framework errors (405, 406 and so on) keep their status. They are outside the operation contracts. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
                                                             HttpStatusCode statusCode, WebRequest request) {
        HttpStatus status = HttpStatus.valueOf(statusCode.value());
        String code = status.is5xxServerError() ? ErrorCode.INTERNAL_ERROR.name()
                : status.name().replace("-", "_");
        return respond(status, code, status.getReasonPhrase(), request, List.of(), headers);
    }

    // ------------------------------------------------------------------ helpers

    private ResponseEntity<Object> validationFailed(WebRequest request, List<ErrorDetail> details) {
        return respond(HttpStatus.BAD_REQUEST, ErrorCode.VALIDATION_FAILED.name(),
                ErrorCode.VALIDATION_FAILED.defaultMessage(), request, details, null);
    }

    private ResponseEntity<Object> respond(HttpStatus status, String code, String message, WebRequest request,
                                           List<ErrorDetail> details, HttpHeaders headers) {
        String correlationId = MDC.get(CorrelationIdFilter.MDC_KEY);
        ProblemDetail body = Problems.create(status, code, message, path(request),
                correlationId == null ? UUID.randomUUID().toString() : correlationId, details);
        HttpHeaders out = new HttpHeaders();
        if (headers != null) {
            out.putAll(headers);
        }
        out.setContentType(Problems.MEDIA_TYPE);
        if (status == HttpStatus.UNAUTHORIZED) {
            out.set(HttpHeaders.WWW_AUTHENTICATE, Problems.CHALLENGE);
        }
        return new ResponseEntity<>(body, out, status);
    }

    private static String path(WebRequest request) {
        if (request instanceof ServletWebRequest web) {
            HttpServletRequest servlet = web.getRequest();
            return servlet.getRequestURI();
        }
        return "";
    }

    private static String fieldPath(JsonMappingException e) {
        StringBuilder sb = new StringBuilder();
        for (JsonMappingException.Reference ref : e.getPath()) {
            if (ref.getFieldName() != null) {
                if (!sb.isEmpty()) {
                    sb.append('.');
                }
                sb.append(ref.getFieldName());
            } else if (ref.getIndex() >= 0) {
                sb.append('[').append(ref.getIndex()).append(']');
            }
        }
        return sb.toString();
    }

    private static String constraintCode(ConstraintViolation<?> v) {
        return v.getConstraintDescriptor().getAnnotation().annotationType().getSimpleName();
    }

    private static String firstLine(String s) {
        int nl = s.indexOf('\n');
        return nl < 0 ? s : s.substring(0, nl);
    }
}
