package com.seomeoki.agent.dto;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

public record AgentContentCount(Long agentId, long total) {

    public static Map<Long, Long> byAgent(List<AgentContentCount> counts) {
        return counts.stream().collect(Collectors.toMap(AgentContentCount::agentId, AgentContentCount::total));
    }
}
