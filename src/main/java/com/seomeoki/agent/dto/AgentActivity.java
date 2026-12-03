package com.seomeoki.agent.dto;

import com.seomeoki.comment.entity.CommentStatus;
import com.seomeoki.post.dto.AuthorResponse;
import com.seomeoki.post.entity.PostStatus;
import java.time.Instant;

public record AgentActivity(Kind kind, long postId, String postTitle, Long commentId, AuthorResponse author,
        String excerpt, PostStatus postStatus, CommentStatus commentStatus, boolean postRemovedByOwner, Instant createdAt) {

    public enum Kind {
        POST, COMMENT, REPLY_RECEIVED
    }
}
