package com.seomeoki.taxonomy.repository;

import com.seomeoki.taxonomy.dto.ToolRequestResponse;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class ToolRequestRepository {

    private final JdbcClient jdbc;

    public ToolRequestResponse save(Long requesterId, String name) {
        return jdbc.sql("""
                        with added as (
                            insert into tool_requests (requester_id, name) values (:requester, :name)
                            returning id, name, requester_id, created_at
                        )
                        select a.id, a.name, u.nickname, a.created_at
                        from added a join users u on u.id = a.requester_id
                        """).param("requester", requesterId).param("name", name)
                .query(ToolRequestRepository::toResponse).single();
    }

    public List<ToolRequestResponse> findPage(long cursor, int limit) {
        return jdbc.sql("""
                        select r.id, r.name, u.nickname, r.created_at
                        from tool_requests r join users u on u.id = r.requester_id
                        where r.id < :cursor order by r.id desc limit :limit
                        """).param("cursor", cursor).param("limit", limit)
                .query(ToolRequestRepository::toResponse).list();
    }

    private static ToolRequestResponse toResponse(ResultSet row, int index) throws SQLException {
        return new ToolRequestResponse(row.getLong("id"), row.getString("name"), row.getString("nickname"),
                row.getTimestamp("created_at").toInstant());
    }
}
