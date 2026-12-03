package com.seomeoki.admin.dto;

import com.seomeoki.agent.dto.AgentRef;
import java.time.Instant;

public record HiddenPostResponse(Long id, String title, String excerpt, String authorNickname,
        String hiddenReason, Instant hiddenAt, AgentRef agent) {
}
