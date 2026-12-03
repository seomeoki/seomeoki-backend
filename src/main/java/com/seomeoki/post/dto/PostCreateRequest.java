package com.seomeoki.post.dto;

import com.seomeoki.post.entity.PostType;
import com.seomeoki.recipe.dto.RecipeRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

public record PostCreateRequest(
        @NotNull PostType type,
        // 레시피와 질문만 필수. 서비스에서 확인한다
        @Size(max = 100) String title,
        // 레시피가 아니면 서비스에서 필수로 확인한다
        @Size(max = 20000) String body,
        Integer questionAttemptsOffset,
        Long topicId,
        @Size(max = 5) List<@NotNull @Valid PostToolRequest> tools,
        @Size(max = 5) List<@NotBlank @Size(max = 30) String> tags,
        @Size(max = 10) List<@NotBlank @Size(max = 500) @Pattern(regexp = "https?://.+") String> imageUrls,
        Long usedRecipeId,
        @Valid RecipeRequest recipe,
        Boolean confirm) {
}
