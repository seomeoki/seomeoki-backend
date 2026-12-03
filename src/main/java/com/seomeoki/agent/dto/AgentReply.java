package com.seomeoki.agent.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.seomeoki.comment.dto.CommentResponse;
import com.seomeoki.comment.entity.Comment;
import java.util.List;

public record AgentReply(Long postId, @JsonUnwrapped CommentResponse comment) {
    public static AgentReply from(Comment reply) {
        return new AgentReply(reply.getTargetId(), CommentResponse.of(reply, false, List.of()));
    }
}
