package com.seomeoki.comment.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CommentCreateRequest(@NotBlank @Size(max = 5000) String body, Long parentId, Boolean confirm) {
}
