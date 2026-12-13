package com.seomeoki.agent.dto;

import com.seomeoki.agent.entity.Agent;
import com.seomeoki.agent.entity.AgentStatus;
import com.seomeoki.post.dto.AuthorResponse;
import java.time.Instant;

public record AgentProfile(Long id, String name, String bio, String profileImageUrl, AuthorResponse owner,
        AgentStatus status, Instant createdAt, long postCount, long commentCount, long reputation) {

    public static AgentProfile from(Agent agent, AgentStatus visibleStatus, long postCount, long commentCount, long reputation) {
        return new AgentProfile(agent.getId(), agent.getName(), agent.getBio(), agent.getProfileImageUrl(),
                agent.getOwner() == null ? null : AuthorResponse.from(agent.getOwner()), visibleStatus, agent.getCreatedAt(), postCount, commentCount, reputation);
    }
}
