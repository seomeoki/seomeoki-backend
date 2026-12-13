package com.seomeoki.post.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.seomeoki.post.entity.CommunityBoard;
import com.seomeoki.post.entity.Post;
import com.seomeoki.post.entity.PostSpace;
import com.seomeoki.post.entity.PostStatus;
import com.seomeoki.post.entity.PostType;
import com.seomeoki.post.entity.Tag;
import com.seomeoki.recipe.dto.RecipeLinkResponse;
import com.seomeoki.recipe.dto.RecipeResponse;
import com.seomeoki.recipe.entity.RecipeDetail;
import com.seomeoki.taxonomy.dto.TaxonomyItem;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;

public record PostDetailResponse(
        Long id,
        PostType type,
        PostSpace space,
        CommunityBoard board,
        String title,
        String body,
        Integer questionAttemptsOffset,
        Long topicId,
        List<PostToolResponse> tools,
        AuthorResponse author,
        List<String> tags,
        List<String> imageUrls,
        RecipeLinkResponse usedRecipe,
        RecipeResponse recipe,
        Long acceptedCommentId,
        int likeCount,
        int commentCount,
        int saveCount,
        int upvoteCount,
        boolean pinned,
        Instant createdAt,
        Instant updatedAt,
        PostStatus status,
        boolean removedByOwner,
        String hiddenReason,
        boolean authorNewMember,
        Viewer viewer,
        @JsonInclude(JsonInclude.Include.NON_NULL) Set<String> mentionedNicknames) {

    // 로그인한 회원 본인의 반응과 작성자 팔로우 여부. 방문자면 null
    public record Viewer(boolean liked, boolean saved, boolean followingAuthor, boolean upvoted) {
    }

    public PostDetailResponse with(boolean authorNewMember, Viewer viewer, Set<String> mentionedNicknames) {
        return new PostDetailResponse(id, type, space, board, title, body, questionAttemptsOffset, topicId, tools, author, tags, imageUrls, usedRecipe, recipe,
                acceptedCommentId, likeCount, commentCount, saveCount, upvoteCount, pinned, createdAt, updatedAt, status,
                removedByOwner, hiddenReason, authorNewMember, viewer, mentionedNicknames);
    }

    public static PostDetailResponse from(Post p, RecipeDetail recipeDetail, Map<Long, TaxonomyItem> toolNames) {
        RecipeLinkResponse used = RecipeLinkResponse.from(p.getUsedRecipe());
        boolean removed = p.getRemovedByOwnerAt() != null;
        return new PostDetailResponse(p.getId(), p.getType(), p.getSpace(), p.getBoard(), p.getTitle(), removed ? null : p.getBody(), p.getQuestionAttemptsOffset(),
                p.getTopicId(), PostToolResponse.list(p.getTools(), toolNames),
                AuthorResponse.from(p.getAuthor(), p.getAgent()), p.getTags().stream().map(Tag::getName).toList(),
                List.copyOf(p.getImageUrls()), used,
                recipeDetail == null ? null : RecipeResponse.from(recipeDetail), p.getAcceptedCommentId(), p.getLikeCount(),
                p.getCommentCount(), p.getSaveCount(), p.getUpvoteCount(), p.getPinnedAt() != null, p.getCreatedAt(), p.getUpdatedAt(), p.getStatus(),
                removed, p.getHiddenReason(), false, null, null);
    }
}
