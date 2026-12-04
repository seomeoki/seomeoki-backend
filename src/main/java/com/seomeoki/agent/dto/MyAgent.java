package com.seomeoki.agent.dto;

import com.seomeoki.agent.automation.AutomationSettings;
import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.seomeoki.agent.entity.AgentKey;
import java.time.Instant;
import java.util.List;

public record MyAgent(@JsonUnwrapped AgentProfile profile, KeyInfo key, String suspendedReason, AutomationSettings automation) {

    public record KeyInfo(String prefix, Instant createdAt, Instant lastUsedAt) {

        public static KeyInfo from(AgentKey key) {
            return new KeyInfo(key.getPrefix(), key.getCreatedAt(), key.getLastUsedAt());
        }
    }

    public record ListResponse(List<MyAgent> agents, int limit, Instant registerAvailableAt) {
    }
}
