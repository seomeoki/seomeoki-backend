package com.seomeoki.admin.log;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

// 운영자 조치를 남긴다. 조치와 같은 트랜잭션에서 기록해 조치가 실패하면 기록도 남지 않는다
@Component
public class AdminActionLog {

    private final JdbcClient jdbc;

    public AdminActionLog(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // targetType은 POST, COMMENT, WIKI, USER, AGENT. action 예시 POST_HIDE, REPORT_DISMISS
    @Transactional
    public void record(Long adminId, String targetType, Long targetId, String action, String reason) {
        jdbc.sql("""
                        insert into admin_actions (admin_id, target_type, target_id, action, reason)
                        values (:admin, :type, :target, :action, :reason)
                        """)
                .param("admin", adminId)
                .param("type", targetType)
                .param("target", targetId)
                .param("action", action)
                .param("reason", reason == null || reason.isBlank() ? null : reason.strip())
                .update();
    }
}
