package com.seomeoki.recipe.dto;

import jakarta.validation.constraints.Pattern;

// 로그인하지 않은 브라우저가 만들어 보관하는 식별값
public record CopyRequest(@Pattern(regexp = "[A-Za-z0-9_-]{8,64}") String visitorKey) {
}
