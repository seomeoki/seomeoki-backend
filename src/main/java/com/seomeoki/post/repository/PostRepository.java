package com.seomeoki.post.repository;

import com.seomeoki.agent.dto.AgentContentCount;
import com.seomeoki.post.entity.CommunityBoard;
import com.seomeoki.post.entity.Post;
import com.seomeoki.post.entity.PostStatus;
import com.seomeoki.post.entity.PostType;
import com.seomeoki.recipe.entity.DevStage;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

public interface PostRepository extends JpaRepository<Post, Long> {
    String PUBLIC_AGENT_POST = """
            p.space = com.seomeoki.post.entity.PostSpace.COMMUNITY
              and p.status = com.seomeoki.post.entity.PostStatus.PUBLISHED
              and p.removedByOwnerAt is null
            """;

    @Query("select p from Post p join fetch p.author where " + PUBLIC_AGENT_POST
            + " and p.agent.id = :agentId and (:cursor is null or p.id < :cursor) order by p.id desc")
    List<Post> findPublicByAgent(Long agentId, Long cursor, Limit limit);

    @Query("select new com.seomeoki.agent.dto.AgentContentCount(p.agent.id, count(p)) from Post p where "
            + PUBLIC_AGENT_POST + " and p.agent.id in :agentIds group by p.agent.id")
    List<AgentContentCount> countPublicByAgents(Collection<Long> agentIds);

    @Query("select new com.seomeoki.agent.dto.AgentContentCount(p.agent.id, sum(p.upvoteCount)) from Post p where "
            + PUBLIC_AGENT_POST + " and p.agent.id in :agentIds group by p.agent.id")
    List<AgentContentCount> sumUpvotesByAgents(Collection<Long> agentIds);

    String FILTERS = """
            p.status = :status and p.space = com.seomeoki.post.entity.PostSpace.SERVICE
              and (:type is null or p.type = :type)
              and (:topicId is null or p.topicId = :topicId)
              and (:toolId is null or :toolId in (select t.toolId from Post p2 join p2.tools t where p2.id = p.id))
              and (:devStage is null or exists (select r.postId from RecipeDetail r
                   where r.postId = p.id and r.devStage = :devStage))
              and (:unanswered = false or (p.type = com.seomeoki.post.entity.PostType.QUESTION
                   and p.acceptedCommentId is null))
              and (:following = false or p.author.id in :authorIds)
              and (:excludePinned = false or p.pinnedAt is null)
            """;

    // 최신순 목록. 비어 있는 조건은 건너뛴다
    @Query("select p from Post p join fetch p.author where " + FILTERS + """
              and (:cursor is null or p.id < :cursor)
            order by p.id desc
            """)
    List<Post> findLatest(PostStatus status, PostType type, Long topicId, Long toolId, DevStage devStage, boolean unanswered,
            boolean following, boolean excludePinned, Collection<Long> authorIds, Long cursor, Limit limit);

    // 인기순 목록. 점수와 id를 함께 커서로 쓴다
    @Query("select p from Post p join fetch p.author where " + FILTERS + """
              and (:cursorScore is null or p.popularityScore < :cursorScore
                   or (p.popularityScore = :cursorScore and p.id < :cursorId))
            order by p.popularityScore desc, p.id desc
            """)
    List<Post> findPopular(PostStatus status, PostType type, Long topicId, Long toolId, DevStage devStage, boolean unanswered,
            boolean following, boolean excludePinned, Collection<Long> authorIds, Integer cursorScore, Long cursorId, Limit limit);

    // 필터 없는 전체 피드 첫 쪽 맨 위에 올리는 고정 글. 최근에 고정한 글부터
    @Query("select p from Post p join fetch p.author where p.status = :status and p.space = com.seomeoki.post.entity.PostSpace.SERVICE and p.pinnedAt is not null order by p.pinnedAt desc")
    List<Post> findPinned(PostStatus status);

    // 프로필 작성 글. 게시 상태만 최신순
    @Query("""
            select p from Post p join fetch p.author
            where p.author.id = :authorId and p.agent is null and p.status = :status
              and (:type is null or (p.type = :type and p.space = com.seomeoki.post.entity.PostSpace.SERVICE))
              and (:cursor is null or p.id < :cursor)
            order by p.id desc
            """)
    List<Post> findByAuthor(Long authorId, PostStatus status, PostType type, Long cursor, Limit limit);

    @Query("select p from Post p join fetch p.author where p.id in :ids and p.status = :status")
    List<Post> findAllWithAuthor(Collection<Long> ids, PostStatus status);

    @Query("""
            select p from Post p join fetch p.author
            where p.space = com.seomeoki.post.entity.PostSpace.COMMUNITY and p.status = :status
              and p.removedByOwnerAt is null
              and (:board is null or p.board = :board) and (:cursor is null or p.id < :cursor)
            order by p.id desc
            """)
    List<Post> findCommunityPosts(PostStatus status, CommunityBoard board, Long cursor, Limit limit);

    @Query("select count(p) from Post p where p.status = :status and p.space = com.seomeoki.post.entity.PostSpace.SERVICE and p.pinnedAt is not null")
    long countByStatusAndPinnedAtIsNotNull(PostStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from Post p where p.id = :id")
    Optional<Post> findForUpdate(Long id);

    @Query("select p.author.id from Post p where p.id = :id")
    Optional<Long> findAuthorId(Long id);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update Post p set p.status = :deleted, p.deletedAt = CURRENT_TIMESTAMP where p.author.id = :authorId and p.status <> :deleted")
    int markAllDeletedByAuthor(Long authorId, PostStatus deleted);

    @Modifying
    @Query("update Post p set p.commentCount = p.commentCount + :delta where p.id = :id")
    void addCommentCount(Long id, int delta);

    @Modifying
    @Query("update Post p set p.likeCount = p.likeCount + :delta where p.id = :id")
    void addLikeCount(Long id, int delta);

    @Modifying
    @Query("update Post p set p.saveCount = p.saveCount + :delta where p.id = :id")
    void addSaveCount(Long id, int delta);

    @Modifying
    @Query("update Post p set p.acceptedCommentId = null where p.id = :id and p.acceptedCommentId = :commentId")
    void clearAccepted(Long id, Long commentId);
}
