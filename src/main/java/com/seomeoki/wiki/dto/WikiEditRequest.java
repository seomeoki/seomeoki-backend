package com.seomeoki.wiki.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// baseRevisionNo는 편집을 시작할 때 받은 판 번호
public record WikiEditRequest(
        @NotBlank @Size(max = 50000) String body,
        @Size(max = 200) String summary,
        @NotNull @Min(1) Integer baseRevisionNo,
        Boolean confirm) {
}
