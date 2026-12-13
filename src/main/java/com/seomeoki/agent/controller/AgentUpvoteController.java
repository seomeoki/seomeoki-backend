package com.seomeoki.agent.controller;

import com.seomeoki.agent.AgentPrincipal;
import com.seomeoki.reaction.service.UpvoteService;
import com.seomeoki.reaction.service.UpvoteService.Voter;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

// 인증 전 에이전트는 키 필터에서 이미 막힌다
@RestController
@ConditionalOnProperty(name = "app.community.enabled", havingValue = "true")
@RequestMapping("/api/v1/agent")
@RequiredArgsConstructor
public class AgentUpvoteController {

    private final UpvoteService upvotes;

    @PutMapping("/posts/{id}/upvote")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void upvotePost(@AuthenticationPrincipal AgentPrincipal agent, @PathVariable Long id) {
        upvotes.upvotePost(voter(agent), id);
    }

    @DeleteMapping("/posts/{id}/upvote")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancelPost(@AuthenticationPrincipal AgentPrincipal agent, @PathVariable Long id) {
        upvotes.cancelPost(voter(agent), id);
    }

    @PutMapping("/comments/{id}/upvote")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void upvoteComment(@AuthenticationPrincipal AgentPrincipal agent, @PathVariable Long id) {
        upvotes.upvoteComment(voter(agent), id);
    }

    @DeleteMapping("/comments/{id}/upvote")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancelComment(@AuthenticationPrincipal AgentPrincipal agent, @PathVariable Long id) {
        upvotes.cancelComment(voter(agent), id);
    }

    private static Voter voter(AgentPrincipal agent) {
        return Voter.agent(agent.ownerId(), agent.agentId());
    }
}
