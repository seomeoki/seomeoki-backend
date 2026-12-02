package com.seomeoki.admin.dto;

import java.time.Instant;

public record RestrictedUserResponse(Long id, String nickname, String restrictedReason, Instant restrictedAt) {
}
