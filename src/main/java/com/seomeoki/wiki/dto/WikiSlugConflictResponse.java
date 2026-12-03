package com.seomeoki.wiki.dto;

import com.seomeoki.common.ErrorResponse;
import java.util.List;

public record WikiSlugConflictResponse(String code, String message, List<ErrorResponse.FieldError> fieldErrors,
        String slug) {
}
