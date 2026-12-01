package com.seomeoki.search.dto;

import com.seomeoki.wiki.WikiKind;
import java.time.Instant;

public record WikiSearchItem(Long id, String slug, String title, WikiKind kind, String excerpt, Instant updatedAt) {
}
