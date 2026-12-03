package com.seomeoki.reaction.repository;

import java.util.List;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

// 좋아요와 저장은 사용자와 글 한 쌍만 있으면 되므로 SQL로 바로 다룬다
@Repository
public class ReactionRepository {

    public enum Kind {
        LIKE("likes"), SAVE("saves");

        final String table;

        Kind(String table) {
            this.table = table;
        }
    }

    private final JdbcClient jdbc;

    public ReactionRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    // 새로 추가했으면 true. 이미 있으면 아무것도 하지 않는다
    public boolean add(Kind kind, Long userId, Long postId) {
        return jdbc.sql("insert into " + kind.table + " (user_id, post_id) values (?, ?) on conflict do nothing")
                .params(userId, postId).update() == 1;
    }

    public boolean remove(Kind kind, Long userId, Long postId) {
        return jdbc.sql("delete from " + kind.table + " where user_id = ? and post_id = ?")
                .params(userId, postId).update() == 1;
    }

    public boolean exists(Kind kind, Long userId, Long postId) {
        return jdbc.sql("select exists (select 1 from " + kind.table + " where user_id = ? and post_id = ?)")
                .params(userId, postId).query(Boolean.class).single();
    }

    public record SavedRow(Long saveId, Long postId) {
    }

    // 저장한 순서의 역순. 저장 id를 커서로 쓴다
    public List<SavedRow> findSaves(Long userId, Long cursor, int limit) {
        return jdbc.sql("""
                        select s.id, s.post_id from saves s
                        join posts p on p.id = s.post_id and p.status = 'PUBLISHED' and p.removed_by_owner_at is null
                        where s.user_id = :userId and (cast(:cursor as bigint) is null or s.id < :cursor)
                        order by s.id desc limit :limit
                        """)
                .param("userId", userId).param("cursor", cursor).param("limit", limit)
                .query((rs, i) -> new SavedRow(rs.getLong("id"), rs.getLong("post_id"))).list();
    }
}
