package com.seomeoki.recipe.dto;

import com.seomeoki.post.entity.Post;

public record RecipeLinkResponse(Long id, String title, boolean deleted) {

    public static RecipeLinkResponse from(Post recipe) {
        if (recipe == null) {
            return null;
        }
        return new RecipeLinkResponse(recipe.getId(), recipe.isPublished() ? recipe.getTitle() : null,
                !recipe.isPublished());
    }
}
