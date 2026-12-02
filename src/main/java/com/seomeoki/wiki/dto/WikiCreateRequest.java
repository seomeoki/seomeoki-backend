package com.seomeoki.wiki.dto;

import com.seomeoki.wiki.WikiKind;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// 제목이 그대로 주소가 되므로 주소에 쓰기 어려운 문자는 받지 않는다
public record WikiCreateRequest(
        @NotBlank @Size(max = 100) @Pattern(regexp = "[가-힣A-Za-z0-9 ._+-]+",
                message = "한글, 영문, 숫자, 공백과 . _ + - 만 쓸 수 있습니다") String title,
        @NotNull WikiKind kind,
        @NotBlank @Size(max = 50000) String body,
        @Size(max = 200) String summary,
        Boolean confirm) {
}
