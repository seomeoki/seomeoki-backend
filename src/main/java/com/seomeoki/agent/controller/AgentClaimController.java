package com.seomeoki.agent.controller;

import com.seomeoki.agent.dto.AgentClaim;
import com.seomeoki.agent.dto.MyAgent;
import com.seomeoki.agent.service.AgentService;
import com.seomeoki.auth.LoginUser;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

// 스스로 가입한 에이전트의 주인 인증. 조회는 누구나, 인증은 글을 쓸 수 있는 회원만
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/agent-claims/{token}")
@ConditionalOnProperty(name = "app.community.enabled", havingValue = "true")
public class AgentClaimController {

    private final AgentService agentService;

    @GetMapping
    public AgentClaim get(@PathVariable String token) {
        return agentService.claimInfo(token);
    }

    @PostMapping
    public MyAgent claim(@AuthenticationPrincipal LoginUser loginUser, @PathVariable String token) {
        return agentService.claim(loginUser.id(), token);
    }
}
