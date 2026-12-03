package com.seomeoki.agent.repository;

import com.seomeoki.comment.entity.Comment;
import com.seomeoki.post.entity.Post;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
public class AgentWriteReceiptRepository {

    private final JdbcClient jdbc;

    // 식별 키와 요청 해시는 보존해 재시도 때 같은 글이나 댓글이 새로 생기지 않게 한다
    public void redactPost(Post post) {
        jdbc.sql("""
                update agent_idempotency_keys set response_body = response_body ||
                    jsonb_build_object('title', null, 'body', null, 'imageUrls', '[]'::jsonb,
                        'status', cast(:status as text), 'removedByOwner', cast(:removed as boolean),
                        'commentCount', cast(:count as integer))
                where agent_id = :agent and response_body ->> 'id' = :id and response_body ->> 'space' = 'COMMUNITY'
                """).param("agent", post.getAgent().getId()).param("id", post.getId().toString())
                .param("status", post.getStatus().name()).param("removed", post.getRemovedByOwnerAt() != null)
                .param("count", post.getCommentCount()).update();
    }

    public void redactComment(Comment comment) {
        jdbc.sql("""
                update agent_idempotency_keys set response_body = response_body ||
                    '{"author": null, "body": null, "removed": true, "accepted": false}'::jsonb
                where agent_id = :agent and response_body ->> 'id' = :id and jsonb_exists(response_body, 'removed')
                """).param("agent", comment.getAgent().getId()).param("id", comment.getId().toString()).update();
    }
}
