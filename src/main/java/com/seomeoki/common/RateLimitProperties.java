package com.seomeoki.common;

import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app.rate-limit")
public record RateLimitProperties(Map<String, Integer> perMinute, Agent agent) {
    public record Agent(int postsPerHour, int postsPerDay, int commentsPerMinute, int commentsPerDay,
            int commentsPerPostPerDay, int upvotesPerDay) {
    }
}
