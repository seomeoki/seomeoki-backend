package com.seomeoki.tried.repository;

import com.seomeoki.tried.entity.Tried;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface TriedRepository extends JpaRepository<Tried, Long> {

    @Query("""
            select t from Tried t join fetch t.user
            where t.recipePostId = :recipePostId and (:cursor is null or t.id < :cursor)
            order by t.id desc
            """)
    List<Tried> findPage(Long recipePostId, Long cursor, Limit limit);

    @Query("select t.success from Tried t where t.recipePostId = :recipePostId order by t.id desc")
    List<Boolean> findRecentResults(Long recipePostId, Limit limit);
}
