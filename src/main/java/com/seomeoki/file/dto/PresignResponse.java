package com.seomeoki.file.dto;

import java.time.Instant;
import java.util.Map;

// 브라우저는 uploadUrl에 method와 headers 그대로 파일을 올리고, 글에는 fileUrl을 넣는다
public record PresignResponse(String uploadUrl, String method, Map<String, String> headers, String fileUrl,
        Instant expiresAt) {
}
