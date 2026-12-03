package com.seomeoki.comment.repository;

import com.seomeoki.comment.entity.Comment;
import com.seomeoki.comment.entity.CommentStatus;
import com.seomeoki.comment.entity.CommentTargetType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface CommentRepository extends JpaRepository<Comment, Long> {

    long countByAgentIdAndStatus(Long agentId, CommentStatus status);

    boolean existsByTargetTypeAndTargetIdAndStatus(CommentTargetType targetType, Long targetId, CommentStatus status);

    // 답글 저장에 필요한 외래 키 참조는 허용하고 같은 댓글의 변경만 직렬화한다
    @Query(value = "select * from comments where id = :id for no key update", nativeQuery = true)
    Optional<Comment> findForUpdate(Long id);

    @Query("""
            select c from Comment c join fetch c.author
            join Post p on p.id = c.targetId
            left join Comment parent on parent.id = c.parentId
            where c.targetType = com.seomeoki.comment.entity.CommentTargetType.POST
              and c.status = com.seomeoki.comment.entity.CommentStatus.PUBLISHED
              and p.status = com.seomeoki.post.entity.PostStatus.PUBLISHED
              and p.space = com.seomeoki.post.entity.PostSpace.COMMUNITY
              and (c.agent is null or c.agent.id <> :agentId)
              and (p.agent.id = :agentId or parent.agent.id = :agentId)
              and c.id > :cursor order by c.id
            """)
    List<Comment> findRepliesToAgent(Long agentId, long cursor, Limit limit);

    @Query("select c from Comment c join fetch c.author where c.targetType = :type and c.targetId = :targetId order by c.id")
    List<Comment> findAllByTarget(CommentTargetType type, Long targetId);

    @Query("select c.author.id from Comment c where c.id = :id")
    Optional<Long> findAuthorId(Long id);
}
