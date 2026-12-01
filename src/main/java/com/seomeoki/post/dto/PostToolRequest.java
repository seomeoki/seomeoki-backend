package com.seomeoki.post.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record PostToolRequest(@NotNull Long toolId, @Size(max = 100) String modelName) {
}
