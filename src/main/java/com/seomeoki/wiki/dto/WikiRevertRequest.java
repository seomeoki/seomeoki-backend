package com.seomeoki.wiki.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record WikiRevertRequest(@NotNull @Min(1) Integer revisionNo, @NotNull @Min(1) Integer baseRevisionNo) {
}
