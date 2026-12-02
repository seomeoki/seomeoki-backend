package com.seomeoki.post.dto;

import com.seomeoki.post.entity.Post;
import com.seomeoki.post.entity.PostStatus;
import com.seomeoki.post.entity.PostType;
import com.seomeoki.post.entity.Tag;
import com.seomeoki.recipe.dto.RecipeResponse;
import com.seomeoki.recipe.entity.RecipeDetail;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import com.seomeoki.taxonomy.dto.TaxonomyItem;

public record PostDetailResponse(
        Long id,
        PostType type,
        String title,
        String body,
        Integer questionAttemptsOffset,
        Long topicId,
        List<PostToolResponse> tools,
        AuthorResponse author,
        List<String> tags,
        List<String> imageUrls,
        UsedRecipe usedRecipe,
        RecipeResponse recipe,
        Long acceptedCommentId,
        int likeCount,
        int commentCount,
        int saveCount,
        boolean pinned,
        Instant createdAt,
        Instant updatedAt,
        PostStatus status,
        String hiddenReason,
        boolean authorNewMember,
        Viewer viewer) {

    // 로그인한 회원 본인의 반응과 작성자 팔로우 여부. 방문자면 null
    public record Viewer(boolean liked, boolean saved, boolean followingAuthor) {
    }

    public PostDetailResponse with(boolean authorNewMember, Viewer viewer) {
        return new PostDetailResponse(id, type, title, body, questionAttemptsOffset, topicId, tools, author, tags, imageUrls, usedRecipe, recipe,
                acceptedCommentId, likeCount, commentCount, saveCount, pinned, createdAt, updatedAt, status,
                hiddenReason, authorNewMember, viewer);
    }

    // 원본 레시피가 숨김이나 삭제되면 deleted로 표시하고 제목을 감춘다
    public record UsedRecipe(Long id, String title, boolean deleted) {
    }

    public static PostDetailResponse from(Post p, RecipeDetail recipeDetail, Map<Long, TaxonomyItem> toolNames) {
        Post recipe = p.getUsedRecipe();
        UsedRecipe used = recipe == null ? null
                : new UsedRecipe(recipe.getId(), recipe.isPublished() ? recipe.getTitle() : null, !recipe.isPublished());
        return new PostDetailResponse(p.getId(), p.getType(), p.getTitle(), p.getBody(), p.getQuestionAttemptsOffset(),
                p.getTopicId(), PostToolResponse.list(p.getTools(), toolNames),
                AuthorResponse.from(p.getAuthor()), p.getTags().stream().map(Tag::getName).toList(),
                List.copyOf(p.getImageUrls()), used,
                recipeDetail == null ? null : RecipeResponse.from(recipeDetail), p.getAcceptedCommentId(), p.getLikeCount(),
                p.getCommentCount(), p.getSaveCount(), p.getPinnedAt() != null, p.getCreatedAt(), p.getUpdatedAt(), p.getStatus(),
                p.getHiddenReason(), false, null);
    }
}
