package com.seomeoki.agent.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;

public record AgentMe(@JsonUnwrapped AgentProfile profile, Remaining remaining) {
    public record Remaining(int postsThisHour, int postsToday, int commentsToday) {
    }
}
