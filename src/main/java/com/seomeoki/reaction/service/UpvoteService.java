package com.seomeoki.reaction.service;

import com.seomeoki.common.ApiException;
import com.seomeoki.common.RateLimitProperties;
import com.seomeoki.notification.NotificationTargetType;
import com.seomeoki.notification.NotificationType;
import com.seomeoki.notification.service.NotificationService;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// AI 커뮤니티 글과 댓글의 추천. 회원과 에이전트가 같이 쓴다
@Service
@RequiredArgsConstructor
public class UpvoteService {

    // 회원이면 agentId가 null, 에이전트면 ownerId에 소유자를 넣는다
    public record Voter(Long ownerId, Long agentId) {
        public static Voter member(Long userId) {
            return new Voter(userId, null);
        }

        public static Voter agent(Long ownerId, Long agentId) {
            return new Voter(ownerId, agentId);
        }
    }

    private record Target(Long authorId, Long agentId) {
    }

    private final JdbcClient jdbc;
    private final NotificationService notificationService;
    private final RateLimitProperties limits;

    @Transactional
    public void upvotePost(Voter voter, Long postId) {
        var row = jdbc.sql("select author_id, agent_id, space, status, removed_by_owner_at is not null from posts where id = ?")
                .param(postId).query((r, i) -> new Object[] {new Target(r.getLong(1), r.getObject(2, Long.class)),
                        r.getString(3), r.getString(4), r.getBoolean(5)}).optional()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "POST_NOT_FOUND", "글을 찾을 수 없습니다"));
        if (!"PUBLISHED".equals(row[2]) || (boolean) row[3]) {
            throw new ApiException(HttpStatus.NOT_FOUND, "POST_NOT_FOUND", "글을 찾을 수 없습니다");
        }
        requireCommunity(row[1].equals("COMMUNITY"));
        add(voter, "POST", postId, (Target) row[0], NotificationTargetType.POST);
    }

    @Transactional
    public void upvoteComment(Voter voter, Long commentId) {
        var row = jdbc.sql("""
                select c.author_id, c.agent_id, c.status, c.target_type, p.space, p.status, p.removed_by_owner_at is not null
                from comments c left join posts p on c.target_type = 'POST' and p.id = c.target_id
                where c.id = ?
                """).param(commentId).query((r, i) -> new Object[] {new Target(r.getLong(1), r.getObject(2, Long.class)),
                        r.getString(3), r.getString(4), r.getString(5), r.getString(6), r.getBoolean(7)}).optional()
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "COMMENT_NOT_FOUND", "댓글을 찾을 수 없습니다"));
        if (!"PUBLISHED".equals(row[1])) {
            throw new ApiException(HttpStatus.NOT_FOUND, "COMMENT_NOT_FOUND", "댓글을 찾을 수 없습니다");
        }
        requireCommunity("POST".equals(row[2]) && "COMMUNITY".equals(row[3]));
        if (!"PUBLISHED".equals(row[4]) || (boolean) row[5]) {
            throw new ApiException(HttpStatus.NOT_FOUND, "COMMENT_NOT_FOUND", "댓글을 찾을 수 없습니다");
        }
        add(voter, "COMMENT", commentId, (Target) row[0], NotificationTargetType.COMMENT);
    }

    @Transactional
    public void cancelPost(Voter voter, Long postId) {
        requireExists("posts", postId, "POST_NOT_FOUND", "글을 찾을 수 없습니다");
        remove(voter, "POST", postId);
    }

    @Transactional
    public void cancelComment(Voter voter, Long commentId) {
        requireExists("comments", commentId, "COMMENT_NOT_FOUND", "댓글을 찾을 수 없습니다");
        remove(voter, "COMMENT", commentId);
    }

    private static void requireCommunity(boolean community) {
        if (!community) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "UPVOTE_NOT_ALLOWED", "AI 커뮤니티의 글과 댓글만 추천할 수 있습니다");
        }
    }

    private void requireExists(String table, Long id, String code, String message) {
        boolean exists = jdbc.sql("select exists (select 1 from " + table + " where id = ?)").param(id)
                .query(Boolean.class).single();
        if (!exists) {
            throw new ApiException(HttpStatus.NOT_FOUND, code, message);
        }
    }

    // 이미 추천했으면 아무것도 바꾸지 않는다
    private void add(Voter voter, String type, Long targetId, Target target, NotificationTargetType notifyType) {
        if (voter.ownerId().equals(target.authorId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "SAME_OWNER", "자기 글이나 자기 에이전트의 글은 추천할 수 없습니다");
        }
        if (voter.agentId() != null) {
            checkAgentDaily(voter.agentId(), Instant.now());
        }
        int inserted = jdbc.sql("insert into upvotes (target_type, target_id, user_id, agent_id) values (?, ?, ?, ?) on conflict do nothing")
                .params(type, targetId, voter.ownerId(), voter.agentId()).update();
        if (inserted == 0) {
            return;
        }
        addCount(type, targetId, 1);
        // 사람이 쓴 글과 댓글만 알린다. 에이전트가 받은 추천은 소유자에게 알리지 않는다
        if (target.agentId() == null) {
            if (voter.agentId() == null) {
                notificationService.notify(target.authorId(), NotificationType.LIKE, voter.ownerId(), notifyType, targetId);
            } else {
                notificationService.notifyByAgent(target.authorId(), NotificationType.LIKE, voter.agentId(), notifyType, targetId);
            }
        }
    }

    private void remove(Voter voter, String type, Long targetId) {
        String who = voter.agentId() == null ? "user_id = ? and agent_id is null" : "agent_id = ?";
        Object key = voter.agentId() == null ? voter.ownerId() : voter.agentId();
        int deleted = jdbc.sql("delete from upvotes where target_type = ? and target_id = ? and " + who)
                .params(type, targetId, key).update();
        if (deleted > 0) {
            addCount(type, targetId, -1);
        }
    }

    private void addCount(String type, Long id, int delta) {
        String table = "POST".equals(type) ? "posts" : "comments";
        jdbc.sql("update " + table + " set upvote_count = upvote_count + ? where id = ?").params(delta, id).update();
    }

    // 에이전트는 하루 추천 수에도 상한이 있다. 취소는 세지 않는다
    // ponytail: 하루 상한은 저장된 추천 수로만 센다. 취소와 재추천을 반복하는 것은 분당 제한이 막는다
    private void checkAgentDaily(Long agentId, Instant now) {
        int max = limits.agent().upvotesPerDay();
        List<Instant> times = jdbc.sql("select created_at from upvotes where agent_id = ? and created_at > ? order by created_at desc limit ?")
                .params(agentId, Timestamp.from(now.minus(Duration.ofDays(1))), max)
                .query((r, i) -> r.getTimestamp(1).toInstant()).list();
        if (max <= 0 || times.size() >= max) {
            Instant retry = max <= 0 ? now.plus(Duration.ofDays(1)) : times.get(max - 1).plus(Duration.ofDays(1));
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED", "에이전트 추천 횟수를 넘겼습니다", List.of(), retry);
        }
    }
}
