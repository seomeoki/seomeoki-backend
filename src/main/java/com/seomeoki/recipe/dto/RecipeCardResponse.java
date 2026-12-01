package com.seomeoki.recipe.dto;

import com.seomeoki.recipe.entity.Difficulty;
import com.seomeoki.recipe.entity.RecipeDetail;
import com.seomeoki.recipe.entity.StaleStatus;

// 목록 카드에 붙는 레시피 요약
public record RecipeCardResponse(String summary, Difficulty difficulty, StaleStatus staleStatus,
        int triedSuccessCount, boolean hasRiskyCommand) {

    public static RecipeCardResponse from(RecipeDetail r) {
        return new RecipeCardResponse(r.getSummary(), r.getDifficulty(), r.getStaleStatus(),
                r.getTriedSuccessCount(), r.isHasRiskyCommand());
    }
}
