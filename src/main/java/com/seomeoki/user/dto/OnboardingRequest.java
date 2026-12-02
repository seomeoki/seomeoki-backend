package com.seomeoki.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Set;

public record OnboardingRequest(
        @NotBlank
        @Pattern(regexp = Nicknames.PATTERN, message = Nicknames.MESSAGE)
        String nickname,
        @NotEmpty(message = "관심 주제를 하나 이상 골라 주세요")
        Set<@NotNull Long> topicIds,
        @NotNull
        @Size(max = 20)
        Set<@NotNull Long> toolIds) {
}
