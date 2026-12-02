package com.seomeoki.common;

import org.springframework.http.HttpStatus;

// 서비스에서 던지는 예외. 상태 코드와 오류 코드를 함께 담는다
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }
}
