package com.seomeoki.recipe.repository;

import com.seomeoki.recipe.entity.CopyEvent;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CopyEventRepository extends JpaRepository<CopyEvent, Long> {

    long countByRecipePostId(Long recipePostId);
}
