package com.seomeoki.tried.repository;

import com.seomeoki.tried.entity.Tried;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface TriedRepository extends JpaRepository<Tried, Long> {

    @Query("select t.recipePostId from Tried t where t.id = :id")
    Optional<Long> findRecipePostId(Long id);

    @Query("""
            select t from Tried t join fetch t.user
            where t.recipePostId = :recipePostId and (:cursor is null or t.id < :cursor)
            order by t.id desc
            """)
    List<Tried> findPage(Long recipePostId, Long cursor, Limit limit);

    // 프로필 써봤어요 탭. 게시 상태 레시피에 남긴 기록만, 레시피 제목과 함께
    @Query("""
            select t, p.title from Tried t join fetch t.user join Post p on p.id = t.recipePostId
            where t.user.id = :userId and p.status = com.seomeoki.post.entity.PostStatus.PUBLISHED
              and (:cursor is null or t.id < :cursor)
            order by t.id desc
            """)
    List<Object[]> findByUser(Long userId, Long cursor, Limit limit);

    // 레시피 요약을 다시 셀 때 쓴다. 성공 수, 실패 수, 최근 성공 시각
    @Query("""
            select count(case when t.success = true then 1 end), count(case when t.success = false then 1 end),
                   max(case when t.success = true then t.createdAt end)
            from Tried t where t.recipePostId = :recipePostId
            """)
    List<Object[]> summarize(Long recipePostId);

    @Query("select t.success from Tried t where t.recipePostId = :recipePostId order by t.id desc")
    List<Boolean> findRecentResults(Long recipePostId, Limit limit);
}
