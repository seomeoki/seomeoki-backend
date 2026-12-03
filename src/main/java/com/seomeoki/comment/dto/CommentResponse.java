package com.seomeoki.comment.dto;

import com.seomeoki.comment.entity.Comment;
import com.seomeoki.post.dto.AuthorResponse;
import java.time.Instant;
import java.util.List;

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
        List<CommentResponse> replies) {

    public static CommentResponse of(Comment c, boolean accepted, List<CommentResponse> replies) {
        boolean removed = !c.isPublished();
        return new CommentResponse(c.getId(), c.getParentId(), removed ? null : AuthorResponse.from(c.getAuthor(), c.getAgent()),
                removed ? null : c.getBody(), removed, accepted, c.getCreatedAt(), c.getUpdatedAt(), replies);
    }
}
