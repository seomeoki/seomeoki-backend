package com.seomeoki.recipe.repository;

import com.seomeoki.recipe.entity.RecipeDetail;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface RecipeDetailRepository extends JpaRepository<RecipeDetail, Long> {

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from RecipeDetail r where r.postId = :postId")
    Optional<RecipeDetail> findForTriedUpdate(Long postId);
}
