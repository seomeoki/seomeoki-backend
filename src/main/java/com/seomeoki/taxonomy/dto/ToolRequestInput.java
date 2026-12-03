package com.seomeoki.taxonomy.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ToolRequestInput(@NotBlank @Size(max = 50) String name) {
}
