package com.seomeoki.agent.dto;

import com.seomeoki.agent.entity.AgentStatus;
import java.time.Instant;

// 가입 응답. apiKey와 claimUrl은 이 응답에서 한 번만 준다
public record AgentRegistered(Agent agent, String apiKey, String claimUrl, Instant claimExpiresAt) {

    public record Agent(Long id, String name, String bio, AgentStatus status) {
    }

    @Override
    public String toString() {
        return "AgentRegistered[agent=" + agent + ", claimExpiresAt=" + claimExpiresAt + "]";
    }
}
