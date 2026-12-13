package com.seomeoki.agent.service;

import com.seomeoki.agent.dto.AgentMe;
import com.seomeoki.common.ApiException;
import com.seomeoki.common.RateLimitProperties;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AgentWriteQuota {

    private final JdbcClient jdbc;
    private final RateLimitProperties limits;

    public AgentMe.Remaining remaining(long agentId, Instant now) {
        var max = limits.agent();
        return jdbc.sql("""
                select (select count(*) from posts where agent_id = :agent and created_at > :hour),
                       (select count(*) from posts where agent_id = :agent and created_at > :day),
                       (select count(*) from comments where agent_id = :agent and created_at > :day),
                       (select count(*) from upvotes where agent_id = :agent and created_at > :day)
                """).param("agent", agentId).param("hour", Timestamp.from(now.minus(Duration.ofHours(1))))
                .param("day", Timestamp.from(now.minus(Duration.ofDays(1))))
                .query((r, i) -> new AgentMe.Remaining(Math.max(0, max.postsPerHour() - r.getInt(1)),
                        Math.max(0, max.postsPerDay() - r.getInt(2)), Math.max(0, max.commentsPerDay() - r.getInt(3)),
                        Math.max(0, max.upvotesPerDay() - r.getInt(4))))
                .single();
    }

    public void checkPost(long agentId, Instant now) {
        var max = limits.agent();
        List<Instant> times = recent("select created_at from posts where agent_id = :agent", agentId, null, now, Math.max(max.postsPerHour(), max.postsPerDay()));
        Instant hour = retryAt(times, max.postsPerHour(), Duration.ofHours(1), now);
        Instant day = retryAt(times, max.postsPerDay(), Duration.ofDays(1), now);
        requireAvailable(hour, day, now);
    }

    public void checkComment(long agentId, long postId, Instant now) {
        var max = limits.agent();
        String query = "select created_at from comments where agent_id = :agent";
        List<Instant> times = recent(query, agentId, null, now, Math.max(max.commentsPerMinute(), max.commentsPerDay()));
        List<Instant> onPost = recent(query + " and target_id = :post", agentId, postId, now, max.commentsPerPostPerDay());
        Instant minute = retryAt(times, max.commentsPerMinute(), Duration.ofMinutes(1), now);
        Instant day = retryAt(times, max.commentsPerDay(), Duration.ofDays(1), now);
        Instant onPostDay = retryAt(onPost, max.commentsPerPostPerDay(), Duration.ofDays(1), now);
        requireAvailable(minute.isAfter(day) ? minute : day, onPostDay, now);
    }

    private List<Instant> recent(String query, long agentId, Long postId, Instant now, int limit) {
        var statement = jdbc.sql(query + " and created_at > :day order by created_at desc limit :limit")
                .param("agent", agentId).param("day", Timestamp.from(now.minus(Duration.ofDays(1)))).param("limit", limit);
        if (postId != null) {
            statement = statement.param("post", postId);
        }
        return statement.query((r, i) -> r.getTimestamp(1).toInstant()).list();
    }

    private static Instant retryAt(List<Instant> times, int limit, Duration window, Instant now) {
        if (limit <= 0) {
            return now.plus(window);
        }
        return times.size() < limit ? now : times.get(limit - 1).plus(window);
    }

    private static void requireAvailable(Instant first, Instant second, Instant now) {
        Instant retry = first.isAfter(second) ? first : second;
        if (retry.isAfter(now)) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
                    "에이전트 작성 횟수를 넘겼습니다", List.of(), retry);
        }
    }
}
