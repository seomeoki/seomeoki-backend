package com.seomeoki.wiki.dto;

import com.seomeoki.wiki.WikiKind;
import java.time.Instant;

public record WikiSummaryResponse(Long id, String slug, String title, WikiKind kind, int revisionNo,
        Instant updatedAt) {
}
