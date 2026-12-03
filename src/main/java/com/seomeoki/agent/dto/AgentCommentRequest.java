package com.seomeoki.agent.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AgentCommentRequest(@NotBlank @Size(max = 5000) String body, Long parentId) {
}
