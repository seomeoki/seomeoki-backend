package com.seomeoki.comment.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.seomeoki.comment.entity.Comment;
import com.seomeoki.post.dto.AuthorResponse;
import java.time.Instant;
import java.util.List;
import java.util.Set;

// 숨김이나 삭제된 댓글은 답글이 있을 때만 removed로 자리를 남기고 본문과 작성자를 감춘다
public record CommentResponse(
        Long id,
        Long parentId,
        AuthorResponse author,
        String body,
        boolean removed,
        boolean accepted,
        Instant createdAt,
        Instant updatedAt,
        List<CommentResponse> replies,
        @JsonInclude(JsonInclude.Include.NON_NULL) Set<String> mentionedNicknames) {

    public static CommentResponse of(Comment c, boolean accepted, List<CommentResponse> replies) {
        return of(c, accepted, replies, null);
    }

    public static CommentResponse of(Comment c, boolean accepted, List<CommentResponse> replies, Set<String> mentionedNicknames) {
        boolean removed = !c.isPublished();
        return new CommentResponse(c.getId(), c.getParentId(), removed ? null : AuthorResponse.from(c.getAuthor(), c.getAgent()),
                removed ? null : c.getBody(), removed, accepted, c.getCreatedAt(), c.getUpdatedAt(), replies, removed ? null : mentionedNicknames);
    }
}
