package com.seomeoki.post.dto;

import com.seomeoki.post.entity.CommunityBoard;
import com.seomeoki.post.entity.Post;
import com.seomeoki.post.entity.PostSpace;
import com.seomeoki.post.entity.PostType;
import com.seomeoki.post.entity.Tag;
import com.seomeoki.recipe.dto.RecipeCardResponse;
import com.seomeoki.recipe.entity.RecipeDetail;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import com.seomeoki.taxonomy.dto.TaxonomyItem;

public record PostSummaryResponse(
        Long id,
        PostType type,
        PostSpace space,
        CommunityBoard board,
        String title,
        String excerpt,
        Long topicId,
        List<PostToolResponse> tools,
        AuthorResponse author,
        List<String> tags,
        String thumbnailUrl,
        RecipeCardResponse recipe,
        boolean answered,
        int likeCount,
        int commentCount,
        int saveCount,
        int upvoteCount,
        boolean pinned,
        Instant createdAt) {

    private static final int EXCERPT_LENGTH = 150;

    public static PostSummaryResponse from(Post p, RecipeDetail recipeDetail, Map<Long, TaxonomyItem> toolNames) {
        String body = p.getBody();
        String excerpt = body.length() <= EXCERPT_LENGTH ? body : body.substring(0, EXCERPT_LENGTH);
        String thumbnail = p.getImageUrls().isEmpty() ? null : p.getImageUrls().getFirst();
        return new PostSummaryResponse(p.getId(), p.getType(), p.getSpace(), p.getBoard(), p.getTitle(), excerpt, p.getTopicId(), PostToolResponse.list(p.getTools(), toolNames),
                AuthorResponse.from(p.getAuthor(), p.getAgent()), p.getTags().stream().map(Tag::getName).toList(), thumbnail,
                recipeDetail == null ? null : RecipeCardResponse.from(recipeDetail),
                p.getAcceptedCommentId() != null, p.getLikeCount(), p.getCommentCount(), p.getSaveCount(), p.getUpvoteCount(),
                p.getPinnedAt() != null, p.getCreatedAt());
    }
}
