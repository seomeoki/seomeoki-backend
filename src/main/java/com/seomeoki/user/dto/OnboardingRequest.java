package com.seomeoki.user.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.Set;

public record OnboardingRequest(
        @NotBlank
        @Pattern(regexp = Nicknames.PATTERN, message = Nicknames.MESSAGE)
        String nickname,
        // 관심 주제와 도구는 비워도 된다
        @NotNull
        Set<@NotNull Long> topicIds,
        @NotNull
        @Size(max = 20)
        Set<@NotNull Long> toolIds,
        @NotNull(message = "약관에 동의해 주세요")
        @AssertTrue(message = "약관에 동의해 주세요")
        Boolean agreed) {
}
