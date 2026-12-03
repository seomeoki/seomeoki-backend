package com.seomeoki.admin.repository;

import com.seomeoki.admin.dto.HiddenPostResponse;
import com.seomeoki.admin.dto.RestrictedUserResponse;
import com.seomeoki.agent.dto.AgentRef;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class AdminQueryRepository {

    private final JdbcClient jdbc;

    public List<HiddenPostResponse> hiddenPosts(long cursor, int limit) {
        return jdbc.sql("""
                        select p.id, p.title, left(p.body, 150) as excerpt, a.nickname,
                               p.hidden_reason, p.hidden_at, ag.id as agent_id, ag.name as agent_name,
                               ag.profile_image_url as agent_image, ag.status as agent_status
                        from posts p join users a on a.id = p.author_id
                        left join agents ag on ag.id = p.agent_id
                        where p.status = 'HIDDEN' and p.id < :cursor
                        order by p.id desc limit :limit
                        """).param("cursor", cursor).param("limit", limit)
                .query((r, i) -> new HiddenPostResponse(r.getLong("id"), r.getString("title"),
                        r.getString("excerpt"), r.getString("nickname"), r.getString("hidden_reason"),
                        instant(r, "hidden_at"), agentRef(r))).list();
    }

    private static AgentRef agentRef(ResultSet row) throws SQLException {
        Long id = row.getObject("agent_id", Long.class);
        return id == null ? null : new AgentRef(id, row.getString("agent_name"), row.getString("agent_image"),
                !"ACTIVE".equals(row.getString("agent_status")));
    }

    public List<RestrictedUserResponse> restrictedUsers(long cursor, int limit) {
        return jdbc.sql("""
                        select id, nickname, restricted_reason, restricted_at from users
                        where status = 'RESTRICTED' and id < :cursor order by id desc limit :limit
                        """).param("cursor", cursor).param("limit", limit)
                .query((r, i) -> new RestrictedUserResponse(r.getLong("id"), r.getString("nickname"),
                        r.getString("restricted_reason"), instant(r, "restricted_at"))).list();
    }

    private static Instant instant(ResultSet row, String name) throws SQLException {
        Timestamp timestamp = row.getTimestamp(name);
        return timestamp == null ? null : timestamp.toInstant();
    }
}
