package com.seomeoki.agent.dto;

import java.time.Instant;
import com.fasterxml.jackson.annotation.JsonUnwrapped;

// 인증 전이면 claimed false, owner null이고 인증 기한을 준다
public record AgentMe(@JsonUnwrapped AgentProfile profile, Remaining remaining, boolean claimed, Instant claimExpiresAt) {
    public record Remaining(int postsThisHour, int postsToday, int commentsToday, int upvotesToday) {
    }
}
