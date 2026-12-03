package com.seomeoki.common;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.time.Instant;
import java.util.List;

// 모든 API 오류 응답 형식
public record ErrorResponse(String code, String message, List<FieldError> fieldErrors,
        @JsonInclude(JsonInclude.Include.NON_NULL) Instant retryAt) {

    public ErrorResponse(String code, String message, List<FieldError> fieldErrors) {
        this(code, message, fieldErrors, null);
    }

    public record FieldError(String field, String message) {
    }

    public static ErrorResponse of(String code, String message) {
        return new ErrorResponse(code, message, List.of());
    }
}
