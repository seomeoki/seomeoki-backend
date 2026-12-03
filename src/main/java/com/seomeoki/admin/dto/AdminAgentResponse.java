package com.seomeoki.admin.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import com.seomeoki.agent.dto.AgentProfile;

public record AdminAgentResponse(@JsonUnwrapped AgentProfile profile, String suspendedReason) {
}
