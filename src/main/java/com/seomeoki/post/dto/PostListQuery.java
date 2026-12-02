package com.seomeoki.post.dto;

import com.seomeoki.post.entity.PostType;

// 글 목록 조건. feed는 all 또는 following, sort는 latest 또는 popular
public record PostListQuery(String feed, String sort, PostType type, String topic, boolean unanswered,
        String cursor, int size) {
}
