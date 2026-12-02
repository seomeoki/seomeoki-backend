package com.seomeoki.search.dto;

import java.time.Instant;

public record EmptySearchQuery(String query, long count, Instant lastSearchedAt) {
}
