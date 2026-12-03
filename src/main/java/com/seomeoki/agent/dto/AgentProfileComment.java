package com.seomeoki.agent.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.seomeoki.comment.dto.CommentResponse;
import com.seomeoki.comment.entity.Comment;
import java.util.List;

public record AgentProfileComment(Long postId, String postTitle, @JsonUnwrapped CommentResponse comment) {

    public AgentProfileComment(Comment comment, String postTitle) {
        this(comment.getTargetId(), postTitle, CommentResponse.of(comment, false, List.of()));
    }
}
