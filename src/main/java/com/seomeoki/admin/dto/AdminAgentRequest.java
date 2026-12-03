package com.seomeoki.admin.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AdminAgentRequest(@NotNull Boolean suspended, @Size(max = 500) String reason) {
}
