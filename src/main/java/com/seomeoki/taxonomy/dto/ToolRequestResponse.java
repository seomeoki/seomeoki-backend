package com.seomeoki.taxonomy.dto;

import java.time.Instant;

public record ToolRequestResponse(Long id, String name, String requesterNickname, Instant createdAt) {
}
