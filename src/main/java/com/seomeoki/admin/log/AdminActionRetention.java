package com.seomeoki.admin.log;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

// 보관 기간이 지난 운영자 조치 기록을 지운다. app.retention.enabled가 true일 때만 만들어진다
@Component
@ConditionalOnProperty(name = "app.retention.enabled", havingValue = "true")
public class AdminActionRetention {

    private static final Logger log = LoggerFactory.getLogger(AdminActionRetention.class);

    private final JdbcClient jdbc;
    private final Duration keep;

    public AdminActionRetention(JdbcClient jdbc, @Value("${app.retention.admin-actions:730d}") Duration keep) {
        this.jdbc = jdbc;
        this.keep = keep;
    }

    @Scheduled(cron = "${app.retention.cron:0 30 4 * * *}")
    public void purge() {
        int deleted = purgeBefore(Instant.now().minus(keep));
        log.info("운영자 조치 기록 {}건 삭제", deleted);
    }

    int purgeBefore(Instant cutoff) {
        return jdbc.sql("delete from admin_actions where created_at < :cutoff")
                .param("cutoff", Timestamp.from(cutoff))
                .update();
    }
}
