package com.seomeoki.wiki.dto;

import com.seomeoki.common.ErrorResponse;
import java.util.List;

// 공통 오류 형식에 현재 판을 더한 409 응답
public record WikiConflictResponse(String code, String message, List<ErrorResponse.FieldError> fieldErrors,
        RevisionResponse current) {
}
