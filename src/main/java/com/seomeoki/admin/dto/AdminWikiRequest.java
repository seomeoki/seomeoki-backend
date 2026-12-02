package com.seomeoki.admin.dto;

import jakarta.validation.constraints.NotNull;

public record AdminWikiRequest(@NotNull Boolean locked) {
}
