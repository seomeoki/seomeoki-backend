package com.seomeoki.post.dto;

import com.seomeoki.post.entity.PostType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

public record PostCreateRequest(
        @NotNull PostType type,
        @NotBlank @Size(max = 100) String title,
        @NotBlank @Size(max = 20000) String body,
        Long topicId,
        @Size(max = 5) List<@NotBlank @Size(max = 30) String> tags,
        @Size(max = 10) List<@NotBlank @Size(max = 500) @Pattern(regexp = "https?://.+") String> imageUrls,
        Long usedRecipeId,
        Boolean confirm) {
}
