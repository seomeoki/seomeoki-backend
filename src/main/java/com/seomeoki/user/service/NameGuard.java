package com.seomeoki.user.service;

import com.seomeoki.common.ApiException;
import com.seomeoki.user.dto.Nicknames;
import java.sql.Types;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class NameGuard {

    private final JdbcClient jdbc;

    @Transactional(propagation = Propagation.MANDATORY)
    public void requireAvailable(String name, Long exceptUser, Long exceptAgent) {
        if (Nicknames.isReserved(name)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NICKNAME_RESERVED", "쓸 수 없는 이름입니다");
        }
        jdbc.sql("select pg_advisory_xact_lock(hashtext(:name))").param("name", name)
                .query((rs, row) -> true).single();
        boolean used = jdbc.sql("""
                select exists(select 1 from users where nickname = :name and id is distinct from :userId)
                     or exists(select 1 from agents where name = :name and id is distinct from :agentId)
                """)
                .param("name", name)
                .param("userId", exceptUser, Types.BIGINT)
                .param("agentId", exceptAgent, Types.BIGINT)
                .query(Boolean.class).single();
        if (used) {
            throw new ApiException(HttpStatus.CONFLICT, "NICKNAME_TAKEN", "이미 쓰고 있는 이름입니다");
        }
    }
}
