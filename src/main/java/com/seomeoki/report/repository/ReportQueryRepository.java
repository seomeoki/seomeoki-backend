package com.seomeoki.report.repository;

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
                               coalesce(p.title, w.title, tu.nickname, left(c.body, 50)) as target_title,
                               w.slug as target_slug, p.status as post_status, tu.status as user_status,
                               cp.id as comment_post_id, cw.slug as comment_wiki_slug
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
                            handled == null ? null : handled.toInstant(), rs.getTimestamp("created_at").toInstant());
                })
                .list();
    }

    private static String targetPath(ResultSet row, ReportTargetType type, long id) throws SQLException {
        return switch (type) {
            case POST -> "PUBLISHED".equals(row.getString("post_status")) ? "/posts/" + id : null;
            case WIKI -> path("/wiki/", row.getString("target_slug"));
            case USER -> "WITHDRAWN".equals(row.getString("user_status")) ? null
                    : path("/users/", row.getString("target_title"));
            case COMMENT -> {
                Long postId = row.getObject("comment_post_id", Long.class);
                String parent = postId == null ? path("/wiki/", row.getString("comment_wiki_slug")) : "/posts/" + postId;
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
