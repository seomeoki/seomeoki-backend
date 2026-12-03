package com.seomeoki.recipe.dto;

import com.seomeoki.recipe.entity.DevStage;
import com.seomeoki.recipe.entity.Difficulty;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;

// 레시피 양식 전체. 수정할 때도 전체를 다시 보낸다
public record RecipeRequest(
        @NotBlank @Size(max = 150) String summary,
        @NotNull Difficulty difficulty,
        DevStage devStage,
        @Size(max = 5000) String prerequisites,
        @NotBlank @Size(max = 20000) String prompt,
        @Size(max = 20) List<@NotBlank @Size(max = 20000) String> steps,
        @Size(max = 5000) String resultText,
        @Size(max = 500) @Pattern(regexp = "https?://.+") String resultLink,
        @Size(max = 5000) String troubleshooting,
        Long sourceRecipeId) {
}
