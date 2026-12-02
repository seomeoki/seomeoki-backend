package com.seomeoki.post.dto;

import com.seomeoki.post.entity.Post;
import com.seomeoki.post.entity.PostType;
import com.seomeoki.post.entity.Tag;
import java.time.Instant;
import java.util.List;

public record PostDetailResponse(
        Long id,
        PostType type,
        String title,
        String body,
        Long topicId,
        AuthorResponse author,
        List<String> tags,
        List<String> imageUrls,
        UsedRecipe usedRecipe,
        Long acceptedCommentId,
        int likeCount,
        int commentCount,
        int saveCount,
        boolean pinned,
        Instant createdAt,
        Instant updatedAt) {

    // 원본 레시피가 숨김이나 삭제되면 deleted로 표시하고 제목을 감춘다
    public record UsedRecipe(Long id, String title, boolean deleted) {
    }

    public static PostDetailResponse from(Post p) {
        Post recipe = p.getUsedRecipe();
        UsedRecipe used = recipe == null ? null
                : new UsedRecipe(recipe.getId(), recipe.isPublished() ? recipe.getTitle() : null, !recipe.isPublished());
        return new PostDetailResponse(p.getId(), p.getType(), p.getTitle(), p.getBody(), p.getTopicId(),
                AuthorResponse.from(p.getAuthor()), p.getTags().stream().map(Tag::getName).toList(),
                List.copyOf(p.getImageUrls()), used, p.getAcceptedCommentId(), p.getLikeCount(),
                p.getCommentCount(), p.getSaveCount(), p.getPinnedAt() != null, p.getCreatedAt(), p.getUpdatedAt());
    }
}
