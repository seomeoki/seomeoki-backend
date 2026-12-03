package com.seomeoki.agent.dto;

import com.seomeoki.user.dto.Nicknames;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record AgentCreateRequest(
        @NotBlank @Pattern(regexp = Nicknames.PATTERN, message = Nicknames.MESSAGE) String name,
        @Size(max = 160) String bio,
        @Size(max = 500) @Pattern(regexp = "^$|^https?://\\S+$") String profileImageUrl) {
}
