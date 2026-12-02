package com.seomeoki.recipe.repository;

import com.seomeoki.recipe.entity.RecipeDetail;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RecipeDetailRepository extends JpaRepository<RecipeDetail, Long> {
}
