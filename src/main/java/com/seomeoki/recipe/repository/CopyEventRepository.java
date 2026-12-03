package com.seomeoki.recipe.repository;

import com.seomeoki.recipe.entity.CopyEvent;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CopyEventRepository extends JpaRepository<CopyEvent, Long> {

    @Modifying
    @Query(value = """
            insert into copy_events (recipe_post_id, user_id, visitor_key, minute_start)
            values (:post, :member, :visitor, date_trunc('minute', now()))
            on conflict (recipe_post_id, minute_start, user_id, visitor_key) where minute_start is not null do nothing
            """, nativeQuery = true)
    void record(@Param("post") Long post, @Param("member") Long member, @Param("visitor") String visitor);

    @Modifying
    @Query(value = "delete from copy_events where minute_start < now() - interval '90 days'", nativeQuery = true)
    void removeExpired();

    long countByRecipePostId(Long recipePostId);
}
