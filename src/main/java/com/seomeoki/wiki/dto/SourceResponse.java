package com.seomeoki.wiki.dto;

// 근거 글이 숨김이나 삭제되면 deleted만 true로 두고 제목은 비운다
public record SourceResponse(Long postId, String type, String title, boolean deleted) {
}
