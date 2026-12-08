package com.seomeoki.admin.log;

import static org.assertj.core.api.Assertions.assertThat;

import com.seomeoki.IntegrationTest;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.repository.UserRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;

class AdminActionRetentionTest extends IntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JdbcClient jdbcClient;

    @Autowired
    UserRepository userRepository;

    @Autowired
    ApplicationContext context;

    @Test
    void purgeRemovesOnlyRowsOlderThanTheCutoff() {
        Long admin = userRepository.save(User.newMember()).getId();
        Long old = insert(admin, "now() - interval '731 days'");
        Long recent = insert(admin, "now() - interval '729 days'");

        new AdminActionRetention(jdbcClient, Duration.ofDays(730)).purgeBefore(Instant.now().minus(Duration.ofDays(730)));

        List<Long> left = jdbc.queryForList("select id from admin_actions where admin_id = ?", Long.class, admin);
        assertThat(left).containsExactly(recent).doesNotContain(old);
    }

    @Test
    void purgeJobIsOffByDefault() {
        assertThat(context.getBeanNamesForType(AdminActionRetention.class)).isEmpty();
    }

    private Long insert(Long admin, String createdAt) {
        return jdbc.queryForObject("insert into admin_actions (admin_id, target_type, target_id, action, created_at)"
                + " values (?, 'POST', 1, 'POST_HIDDEN', " + createdAt + ") returning id", Long.class, admin);
    }
}
