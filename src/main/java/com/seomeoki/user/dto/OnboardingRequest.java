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
        Boolean agreed,
        // 동의한 약관 버전과 만 14세 이상 확인
        @NotBlank(message = "약관 버전이 필요합니다")
        @Size(max = 32)
        String termsVersion,
        @NotNull(message = "만 14세 이상인지 확인해 주세요")
        @AssertTrue(message = "만 14세 이상만 가입할 수 있습니다")
        Boolean ageConfirmed) {
}
