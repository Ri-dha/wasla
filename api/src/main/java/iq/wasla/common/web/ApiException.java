package iq.wasla.common.web;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.HttpStatus;

/** An error with a stable machine-readable code that the frontend translates. */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final Map<String, String> fields;

    public ApiException(HttpStatus status, String code, String message) {
        this(status, code, message, Map.of());
    }

    private ApiException(HttpStatus status, String code, String message, Map<String, String> fields) {
        super(message);
        this.status = status;
        this.code = code;
        this.fields = Collections.unmodifiableMap(new LinkedHashMap<>(fields));
    }

    /** 400 {@code validation_failed} with {@code fields: {field: message}}, the shape bean validation answers with. */
    public static ApiException invalidField(String field, String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "validation_failed", message, Map.of(field, message));
    }

    /** 400 {@code validation_failed} naming every refused field at once. */
    public static ApiException invalidFields(Map<String, String> fields) {
        return new ApiException(HttpStatus.BAD_REQUEST, "validation_failed", "Validation failed", fields);
    }

    /** Any other error that is about one field, e.g. 409 {@code invalid_state} for a field that is locked. */
    public static ApiException aboutField(HttpStatus status, String code, String field, String message) {
        return new ApiException(status, code, message, Map.of(field, message));
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }

    /** The field the error is about, or the first of several; null when it is about none. */
    public String field() {
        return fields.isEmpty() ? null : fields.keySet().iterator().next();
    }

    public Map<String, String> fields() {
        return fields;
    }
}
