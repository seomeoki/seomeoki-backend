package com.seomeoki.wiki.dto;

import com.seomeoki.wiki.WikiKind;
import java.time.Instant;
import java.util.List;

public record WikiDocumentResponse(String slug, String title, WikiKind kind, boolean locked, int revisionNo,
        String body, EditorResponse lastEditor, Instant updatedAt, List<SourceResponse> sources) {
}
