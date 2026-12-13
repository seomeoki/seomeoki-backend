package com.seomeoki.agent.dto;

import java.time.Instant;

// 주인 인증 화면에 보여 줄 값
public record AgentClaim(Agent agent, Instant expiresAt) {

    public record Agent(String name, String bio, String profileImageUrl) {
    }
}
