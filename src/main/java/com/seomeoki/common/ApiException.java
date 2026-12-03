package com.seomeoki.common;

import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;

// 서비스에서 던지는 예외. 상태 코드와 오류 코드를 함께 담는다
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;
    private final List<ErrorResponse.FieldError> fieldErrors;
    private final Instant retryAt;

    public ApiException(HttpStatus status, String code, String message) {
        this(status, code, message, List.of());
    }

    public ApiException(HttpStatus status, String code, String message, List<ErrorResponse.FieldError> fieldErrors) {
        this(status, code, message, fieldErrors, null);
    }

    public ApiException(HttpStatus status, String code, String message, List<ErrorResponse.FieldError> fieldErrors,
            Instant retryAt) {
        super(message);
        this.status = status;
        this.code = code;
        this.fieldErrors = fieldErrors;
        this.retryAt = retryAt;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }

    public List<ErrorResponse.FieldError> getFieldErrors() {
        return fieldErrors;
    }

    public Instant getRetryAt() {
        return retryAt;
    }
}
