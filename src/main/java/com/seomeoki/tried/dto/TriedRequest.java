package com.seomeoki.tried.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record TriedRequest(
        @NotNull Boolean success,
        Long toolId,
        @Size(max = 1000) String note,
        @Size(max = 500) String imageUrl,
        Boolean confirm) {
}
