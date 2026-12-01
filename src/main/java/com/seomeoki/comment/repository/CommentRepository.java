package com.seomeoki.comment.repository;

import com.seomeoki.comment.entity.Comment;
import com.seomeoki.comment.entity.CommentTargetType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface CommentRepository extends JpaRepository<Comment, Long> {

    @Query("select c from Comment c join fetch c.author where c.targetType = :type and c.targetId = :targetId order by c.id")
    List<Comment> findAllByTarget(CommentTargetType type, Long targetId);

    @Query("select c.author.id from Comment c where c.id = :id")
    Optional<Long> findAuthorId(Long id);
}
