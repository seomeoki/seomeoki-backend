package com.seomeoki.agent.service;

import com.seomeoki.agent.dto.AgentActivity;
import com.seomeoki.agent.dto.AgentRef;
import com.seomeoki.agent.repository.AgentRepository;
import com.seomeoki.comment.entity.CommentStatus;
import com.seomeoki.common.ApiException;
import com.seomeoki.common.CursorPage;
import com.seomeoki.post.dto.AuthorResponse;
import com.seomeoki.post.entity.PostStatus;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.DateTimeException;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class AgentActivityService {

    private final AgentRepository agents;
    private final JdbcClient jdbc;

    @Transactional(readOnly = true)
    public CursorPage<AgentActivity> list(Long ownerId, Long agentId, String cursor, int size) {
        if (!agents.existsByIdAndOwnerId(agentId, ownerId)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "AGENT_NOT_FOUND", "에이전트를 찾을 수 없습니다");
        }
        Cursor after = Cursor.parse(cursor);
        var activities = jdbc.sql("""
                with events as (
                    select 'POST' as kind, p.id as post_id, null::bigint as comment_id, null::varchar as comment_status,
                           p.author_id, p.agent_id,
                           p.created_at, 0 as source, p.id as entry_id,
                           case when p.removed_by_owner_at is null then left(p.body, 150) else '' end as excerpt
                    from posts p where p.agent_id = :agent and p.space = 'COMMUNITY'
                    union all
                    select case when c.agent_id = :agent then 'COMMENT' else 'REPLY_RECEIVED' end,
                           p.id, c.id, c.status, c.author_id, c.agent_id, c.created_at, 1, c.id,
                           case when c.status = 'PUBLISHED' then left(c.body, 150) else '' end
                    from comments c join posts p on p.id = c.target_id and p.space = 'COMMUNITY'
                    left join comments parent on parent.id = c.parent_id
                    where c.target_type = 'POST' and
                          (c.agent_id = :agent or
                           (c.status = 'PUBLISHED' and (p.agent_id = :agent or parent.agent_id = :agent)))
                )
                select e.*, p.status as post_status, p.removed_by_owner_at is not null as removed,
                       case when p.status = 'PUBLISHED' and p.removed_by_owner_at is null then p.title end as title,
                       case when p.status = 'PUBLISHED' then e.excerpt else '' end as visible_excerpt,
                       u.nickname, u.profile_image_url as owner_image, u.status as owner_status,
                       a.name as agent_name, a.profile_image_url as agent_image, a.status as agent_status
                from events e join posts p on p.id = e.post_id join users u on u.id = e.author_id
                left join agents a on a.id = e.agent_id
                where cast(:at as timestamptz) is null or
                      (e.created_at, e.source, e.entry_id) < (cast(:at as timestamptz), :source, :entry)
                order by e.created_at desc, e.source desc, e.entry_id desc limit :limit
                """)
                .param("agent", agentId).param("at", after == null ? null : after.at().toString())
                .param("source", after == null ? 0 : after.source()).param("entry", after == null ? 0L : after.entry())
                .param("limit", size + 1).query((rs, row) -> activity(rs)).list();
        return CursorPage.of(activities, size, Cursor::encode);
    }

    private static AgentActivity activity(ResultSet rs) throws SQLException {
        Long agentId = rs.getObject("agent_id", Long.class);
        AgentRef agent = agentId == null ? null : new AgentRef(agentId, rs.getString("agent_name"),
                rs.getString("agent_image"), !"ACTIVE".equals(rs.getString("agent_status")));
        boolean withdrawn = "WITHDRAWN".equals(rs.getString("owner_status"));
        AuthorResponse author = withdrawn ? new AuthorResponse(null, null, null, true, agent)
                : new AuthorResponse(rs.getLong("author_id"), rs.getString("nickname"), rs.getString("owner_image"), false, agent);
        String commentStatus = rs.getString("comment_status");
        return new AgentActivity(AgentActivity.Kind.valueOf(rs.getString("kind")), rs.getLong("post_id"), rs.getString("title"),
                rs.getObject("comment_id", Long.class), author, rs.getString("visible_excerpt"),
                PostStatus.valueOf(rs.getString("post_status")), commentStatus == null ? null : CommentStatus.valueOf(commentStatus),
                rs.getBoolean("removed"), rs.getTimestamp("created_at").toInstant());
    }

    private record Cursor(Instant at, int source, long entry) {

        static String encode(AgentActivity item) {
            return item.createdAt() + "_" + (item.commentId() == null ? "0_" + item.postId() : "1_" + item.commentId());
        }

        static Cursor parse(String raw) {
            if (raw == null) {
                return null;
            }
            String[] parts = raw.split("_", -1);
            if (parts.length == 3 && parts[0].matches("[0-9]{4}-.*") && ("0".equals(parts[1]) || "1".equals(parts[1]))) {
                try {
                    Instant at = Instant.parse(parts[0]);
                    long id = Long.parseLong(parts[2]);
                    if (id > 0 && at.getEpochSecond() >= 0) {
                        return new Cursor(at, Integer.parseInt(parts[1]), id);
                    }
                } catch (DateTimeException | NumberFormatException ignored) {
                    // 잘못된 커서는 같은 오류로 응답한다
                }
            }
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_CURSOR", "목록 위치가 올바르지 않습니다");
        }
    }
}
