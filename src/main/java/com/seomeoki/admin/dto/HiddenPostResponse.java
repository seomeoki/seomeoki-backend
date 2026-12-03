package com.seomeoki.admin.dto;

import java.time.Instant;

public record HiddenPostResponse(Long id, String title, String excerpt, String authorNickname,
        String hiddenReason, Instant hiddenAt) {
}
