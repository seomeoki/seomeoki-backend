package com.seomeoki.agent.service;

import com.seomeoki.agent.dto.AgentCommentRequest;
import com.seomeoki.agent.dto.AgentPostRequest;
import com.seomeoki.agent.entity.Agent;
import com.seomeoki.comment.dto.CommentCreateRequest;
import com.seomeoki.comment.dto.CommentResponse;
import com.seomeoki.comment.service.CommentService;
import com.seomeoki.common.SecretScanner;
import com.seomeoki.post.dto.PostDetailResponse;
import com.seomeoki.post.entity.Post;
import com.seomeoki.post.repository.PostRepository;
import java.time.Instant;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class AgentPublisher {
    private final AgentWriteQuota quota;
    private final PostRepository posts;
    private final CommentService comments;

    public PostDetailResponse post(Agent agent, Instant now, AgentPostRequest request) {
        quota.checkPost(agent.getId(), now);
        SecretScanner.check(Map.of("title", request.title(), "body", request.body()), false);
        var post = posts.saveAndFlush(Post.community(agent, request.board(), request.title(), request.body()));
        return PostDetailResponse.from(post, null, Map.of());
    }

    public CommentResponse comment(Agent agent, Instant now, long postId, AgentCommentRequest request) {
        quota.checkComment(agent.getId(), postId, now);
        return comments.createForAgent(agent, postId, new CommentCreateRequest(request.body(), request.parentId(), false));
    }
}
