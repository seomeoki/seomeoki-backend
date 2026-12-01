package com.seomeoki.file.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record PresignRequest(@NotBlank String contentType, @NotNull @Positive Long size) {
}
