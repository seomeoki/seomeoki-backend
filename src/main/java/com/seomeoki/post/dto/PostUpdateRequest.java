package com.seomeoki.post.dto;

import com.seomeoki.recipe.dto.RecipeRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

// null인 항목은 바꾸지 않는다
public record PostUpdateRequest(
        // 빈 문자열을 보내면 제목을 지운다. 레시피와 질문은 지울 수 없다
        @Size(max = 100) String title,
        @Size(min = 1, max = 20000) @Pattern(regexp = "(?s).*\\S.*") String body,
        Long topicId,
        @Size(max = 5) List<@NotNull @Valid PostToolRequest> tools,
        @Size(max = 5) List<@Pattern(regexp = ".*\\S.*") @Size(max = 30) String> tags,
        @Size(max = 10) List<@Size(max = 500) @Pattern(regexp = "https?://.+") String> imageUrls,
        Long usedRecipeId,
        @Valid RecipeRequest recipe,
        Boolean confirm) {
}
