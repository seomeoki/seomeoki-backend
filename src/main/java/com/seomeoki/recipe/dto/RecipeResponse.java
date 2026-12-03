package com.seomeoki.recipe.dto;

import com.seomeoki.recipe.entity.DevStage;
import com.seomeoki.recipe.entity.Difficulty;
import com.seomeoki.recipe.entity.RecipeDetail;
import com.seomeoki.recipe.entity.StaleStatus;
import java.time.Instant;
import java.util.List;

public record RecipeResponse(
        String summary,
        Difficulty difficulty,
        DevStage devStage,
        String prerequisites,
        String prompt,
        List<String> steps,
        String resultText,
        String resultLink,
        String troubleshooting,
        Instant verifiedAt,
        StaleStatus staleStatus,
        boolean hasRiskyCommand,
        TriedSummary tried,
        RecipeLinkResponse sourceRecipe) {

    public record TriedSummary(int successCount, int failCount, Instant lastSuccessAt) {
    }

    public static RecipeResponse from(RecipeDetail r) {
        return new RecipeResponse(r.getSummary(), r.getDifficulty(), r.getDevStage(), r.getPrerequisites(),
                r.getPrompt(), List.copyOf(r.getSteps()), r.getResultText(), r.getResultLink(),
                r.getTroubleshooting(), r.getVerifiedAt(), r.getStaleStatus(), r.isHasRiskyCommand(),
                new TriedSummary(r.getTriedSuccessCount(), r.getTriedFailCount(), r.getLastSuccessAt()),
                RecipeLinkResponse.from(r.getSourceRecipe()));
    }
}
