package com.seomeoki.wiki.dto;

import com.seomeoki.wiki.WikiKind;
import java.time.Instant;
import java.util.List;

// id는 신고 대상 지정용
public record WikiDocumentResponse(Long id, String slug, String title, WikiKind kind, boolean locked, int revisionNo,
        String body, EditorResponse lastEditor, Instant updatedAt, List<SourceResponse> sources) {
}
