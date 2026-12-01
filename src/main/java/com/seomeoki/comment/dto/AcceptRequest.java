package com.seomeoki.comment.dto;

import jakarta.validation.constraints.NotNull;

public record AcceptRequest(@NotNull Long commentId) {
}
