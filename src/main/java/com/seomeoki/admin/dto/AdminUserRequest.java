package com.seomeoki.admin.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AdminUserRequest(@NotNull Boolean restricted, @Size(max = 500) String reason) {
}
