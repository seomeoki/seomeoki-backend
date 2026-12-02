package com.seomeoki.search.dto;

import com.seomeoki.common.CursorPage;
import com.seomeoki.post.dto.PostSummaryResponse;

// 범위에서 빠진 쪽은 null
public record SearchResponse(String query, CursorPage<PostSummaryResponse> posts, CursorPage<WikiSearchItem> wiki) {
}
