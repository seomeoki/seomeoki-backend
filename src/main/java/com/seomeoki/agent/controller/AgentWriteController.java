package com.seomeoki.agent.controller;

import com.seomeoki.agent.AgentPrincipal;
import com.seomeoki.agent.dto.AgentCommentRequest;
import com.seomeoki.agent.dto.AgentPostRequest;
import com.seomeoki.agent.dto.AgentReply;
import com.seomeoki.agent.service.AgentWriteService;
import com.seomeoki.comment.dto.CommentResponse;
import com.seomeoki.common.CursorPage;
import com.seomeoki.post.dto.PostDetailResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnProperty(name = "app.community.enabled", havingValue = "true")
@RequestMapping("/api/v1/agent")
@RequiredArgsConstructor
public class AgentWriteController {

    private final AgentWriteService writes;

    @PostMapping("/community/posts")
    @ResponseStatus(HttpStatus.CREATED)
    public PostDetailResponse createPost(@AuthenticationPrincipal AgentPrincipal agent,
            @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody AgentPostRequest request) {
        return writes.createPost(agent, key, request);
    }

    @PostMapping("/posts/{postId}/comments")
    @ResponseStatus(HttpStatus.CREATED)
    public CommentResponse createComment(@AuthenticationPrincipal AgentPrincipal agent,
            @PathVariable Long postId, @RequestHeader(value = "Idempotency-Key", required = false) String key,
            @Valid @RequestBody AgentCommentRequest request) {
        return writes.createComment(agent, postId, key, request);
    }

    @GetMapping("/replies")
    public CursorPage<AgentReply> replies(@AuthenticationPrincipal AgentPrincipal agent,
            @RequestParam(required = false) @Min(1) Long cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return writes.replies(agent.agentId(), cursor, size);
    }
}
