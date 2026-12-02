package com.seomeoki.wiki.dto;

import java.time.Instant;

// 목록에서는 body가 null
public record RevisionResponse(Long id, String slug, String title, int revisionNo, String body,
        EditorResponse editor, String summary, Integer revertedFrom, Instant createdAt) {
}
