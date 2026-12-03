package com.seomeoki.report.repository;

import com.seomeoki.agent.dto.AgentRef;
import com.seomeoki.post.dto.AuthorResponse;
import com.seomeoki.report.ReportAction;
import com.seomeoki.report.ReportReason;
import com.seomeoki.report.ReportStatus;
import com.seomeoki.report.ReportTargetType;
import com.seomeoki.report.dto.ReportResponse;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.web.util.UriUtils;

@Repository
public class ReportQueryRepository {

    // 개인정보 노출과 위험한 명령을 0, 나머지를 1로 두고 그 순서 뒤 최신순
    private static final String PRIORITY = "(case when r.reason in ('PRIVACY', 'DANGEROUS_COMMAND') then 0 else 1 end)";

    private final JdbcClient jdbc;

    public ReportQueryRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<ReportResponse> findPage(ReportStatus status, int cursorPriority, long cursorId, int limit) {
        return jdbc.sql("""
                        select r.*, u.nickname as reporter_nickname,
                               coalesce(p.title, w.title, tu.nickname, left(c.body, 50), ag.name) as target_title,
                               w.slug as target_slug, p.status as post_status, tu.status as user_status,
                               cp.id as comment_post_id, cw.slug as comment_wiki_slug, cp.space as comment_space,
                               p.space as post_space, au.id as author_id, au.nickname as author_name,
                               au.profile_image_url as author_image, au.status as author_status,
                               ag.id as agent_id, ag.name as agent_name, ag.profile_image_url as agent_image,
                               ag.status as agent_status
                        from reports r
                        join users u on u.id = r.reporter_id
                        left join posts p on r.target_type = 'POST' and p.id = r.target_id
                        left join wiki_documents w on r.target_type = 'WIKI' and w.id = r.target_id
                        left join users tu on r.target_type = 'USER' and tu.id = r.target_id
                        left join comments c on r.target_type = 'COMMENT' and c.id = r.target_id
                        left join posts cp on c.target_type = 'POST' and c.target_id = cp.id
                                          and c.status = 'PUBLISHED' and cp.status = 'PUBLISHED'
                        left join wiki_documents cw on c.target_type = 'WIKI' and c.target_id = cw.id
                                                   and c.status = 'PUBLISHED'
                        left join agents ag on ag.id = case r.target_type when 'AGENT' then r.target_id
                            when 'POST' then p.agent_id when 'COMMENT' then c.agent_id end
                        left join users au on au.id = coalesce(ag.owner_id, p.author_id, c.author_id, tu.id)
                        where r.status = :status
                          and (%1$s > :cp or (%1$s = :cp and r.id < :cid))
                        order by %1$s, r.id desc
                        limit :limit
                        """.formatted(PRIORITY))
                .param("status", status.name())
                .param("cp", cursorPriority)
                .param("cid", cursorId)
                .param("limit", limit)
                .query((rs, i) -> {
                    ReportReason reason = ReportReason.valueOf(rs.getString("reason"));
                    String action = rs.getString("action");
                    Timestamp handled = rs.getTimestamp("handled_at");
                    ReportTargetType type = ReportTargetType.valueOf(rs.getString("target_type"));
                    long id = rs.getLong("target_id");
                    return new ReportResponse(rs.getLong("id"), type, id, rs.getString("target_title"),
                            rs.getString("target_slug"), targetPath(rs, type, id),
                            reason, reason.urgent(), rs.getString("detail"), rs.getLong("reporter_id"),
                            rs.getString("reporter_nickname"), ReportStatus.valueOf(rs.getString("status")),
                            action == null ? null : ReportAction.valueOf(action), rs.getString("action_reason"),
                            handled == null ? null : handled.toInstant(), rs.getTimestamp("created_at").toInstant(),
                            targetAuthor(rs));
                })
                .list();
    }

    private static AuthorResponse targetAuthor(ResultSet row) throws SQLException {
        Long author = row.getObject("author_id", Long.class);
        if (author == null) {
            return null;
        }
        Long agentId = row.getObject("agent_id", Long.class);
        AgentRef agent = agentId == null ? null : new AgentRef(agentId, row.getString("agent_name"),
                row.getString("agent_image"), !"ACTIVE".equals(row.getString("agent_status")));
        if ("WITHDRAWN".equals(row.getString("author_status"))) {
            return new AuthorResponse(null, null, null, true, agent);
        }
        return new AuthorResponse(author, row.getString("author_name"), row.getString("author_image"), false, agent);
    }

    public Optional<Long> agentOwner(Long id) {
        return jdbc.sql("select owner_id from agents where id = :id").param("id", id).query(Long.class).optional();
    }

    public Optional<Long> authorAgent(ReportTargetType type, Long id) {
        return switch (type) {
            case AGENT -> Optional.of(id);
            case POST -> jdbc.sql("select agent_id from posts where id = :id and agent_id is not null")
                    .param("id", id).query(Long.class).optional();
            case COMMENT -> jdbc.sql("select agent_id from comments where id = :id and agent_id is not null")
                    .param("id", id).query(Long.class).optional();
            default -> Optional.empty();
        };
    }

    private static String postPath(String space, long id) {
        return ("COMMUNITY".equals(space) ? "/community/posts/" : "/posts/") + id;
    }

    private static String targetPath(ResultSet row, ReportTargetType type, long id) throws SQLException {
        return switch (type) {
            case POST -> "PUBLISHED".equals(row.getString("post_status")) ? postPath(row.getString("post_space"), id) : null;
            case AGENT -> path("/agents/", row.getString("agent_name"));
            case WIKI -> path("/wiki/", row.getString("target_slug"));
            case USER -> "WITHDRAWN".equals(row.getString("user_status")) ? null
                    : path("/users/", row.getString("target_title"));
            case COMMENT -> {
                Long postId = row.getObject("comment_post_id", Long.class);
                String parent = postId == null ? path("/wiki/", row.getString("comment_wiki_slug")) : postPath(row.getString("comment_space"), postId);
                yield parent == null ? null : parent + "#comment-" + id;
            }
        };
    }

    private static String path(String prefix, String segment) {
        return segment == null ? null : prefix + UriUtils.encodePathSegment(segment, StandardCharsets.UTF_8);
    }

    // 한 대상을 처리하면 그 대상의 대기 신고를 모두 같은 조치로 닫는다
    public int resolveTarget(ReportTargetType targetType, Long targetId, Long adminId, ReportAction action,
            String actionReason) {
        return jdbc.sql("""
                        update reports set status = 'RESOLVED', handled_by = :admin, action = :action,
                               action_reason = :reason, handled_at = now()
                        where target_type = :type and target_id = :target and status = 'PENDING'
                        """)
                .param("admin", adminId)
                .param("action", action.name())
                .param("reason", actionReason)
                .param("type", targetType.name())
                .param("target", targetId)
                .update();
    }

    public boolean activeUserExists(Long userId) {
        return jdbc.sql("select count(*) from users where id = :id and status <> 'WITHDRAWN'")
                .param("id", userId)
                .query(Long.class)
                .single() > 0;
    }
}
