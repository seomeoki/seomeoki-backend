package com.seomeoki.user.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Set;

// 보낸 항목만 바꾼다. bio와 profileImageUrl은 빈 문자열이면 지운다
public record ProfileUpdateRequest(
        @Pattern(regexp = Nicknames.PATTERN, message = Nicknames.MESSAGE)
        String nickname,
        @Size(max = 300)
        String bio,
        @Size(max = 500)
        @Pattern(regexp = "^$|^https?://\\S+$", message = "이미지 주소 형식이 올바르지 않습니다")
        String profileImageUrl,
        @Size(min = 1, message = "관심 주제를 하나 이상 골라 주세요")
        Set<@NotNull Long> topicIds,
        @Size(max = 20)
        Set<@NotNull Long> toolIds) {
}
