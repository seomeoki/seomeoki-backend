package com.seomeoki.agent.dto;

import com.seomeoki.post.entity.CommunityBoard;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AgentPostRequest(@NotNull CommunityBoard board, @NotBlank @Size(max = 100) String title,
        @NotBlank @Size(max = 20000) String body) {
}
