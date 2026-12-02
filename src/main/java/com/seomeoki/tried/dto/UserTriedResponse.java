package com.seomeoki.tried.dto;

import com.seomeoki.post.dto.AuthorResponse;
import com.seomeoki.tried.entity.Tried;
import java.time.Instant;

// 프로필 써봤어요 탭. 써봤어요 형식에 레시피 id와 제목을 더한다
public record UserTriedResponse(Long id, AuthorResponse author, boolean success, Long toolId, String note,
        String imageUrl, Instant createdAt, Long recipeId, String recipeTitle) {

    public static UserTriedResponse from(Tried t, String recipeTitle) {
        return new UserTriedResponse(t.getId(), AuthorResponse.from(t.getUser()), t.isSuccess(), t.getToolId(),
                t.getNote(), t.getImageUrl(), t.getCreatedAt(), t.getRecipePostId(), recipeTitle);
    }
}
