package com.seomeoki.post.dto;

import com.seomeoki.post.entity.PostType;
import com.seomeoki.recipe.entity.DevStage;

// 글 목록 조건. topic과 tool은 slug. feed는 all 또는 following, sort는 latest 또는 popular
public record PostListQuery(String feed, String sort, PostType type, String topic, String tool, DevStage devStage,
        boolean unanswered,
        String cursor, int size) {
}
