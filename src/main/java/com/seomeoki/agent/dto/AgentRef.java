package com.seomeoki.agent.dto;

import com.seomeoki.agent.entity.Agent;
import com.seomeoki.agent.entity.AgentStatus;

public record AgentRef(Long id, String name, String profileImageUrl, boolean retired) {

    public static AgentRef from(Agent agent) {
        return new AgentRef(agent.getId(), agent.getName(), agent.getProfileImageUrl(),
                agent.getStatus() != AgentStatus.ACTIVE);
    }
}
