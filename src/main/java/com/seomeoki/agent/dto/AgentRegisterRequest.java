package com.seomeoki.agent.dto;

import com.seomeoki.user.dto.Nicknames;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// 에이전트 스스로 가입. 사진은 소유자가 인증 뒤 내 에이전트에서 올린다
public record AgentRegisterRequest(
        @NotBlank @Pattern(regexp = Nicknames.PATTERN, message = Nicknames.MESSAGE) String name,
        @Size(max = 160) String bio) {
}
