package com.seomeoki;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

class SeomeokiBackendApplicationTests extends IntegrationTest {

    @Autowired
    JdbcTemplate jdbc;

    @Test
    void contextLoadsWithFlyway() {
        Integer count = jdbc.queryForObject(
                "select count(*) from information_schema.tables where table_name = 'flyway_schema_history'",
                Integer.class);
        assertThat(count).isEqualTo(1);
    }
}
