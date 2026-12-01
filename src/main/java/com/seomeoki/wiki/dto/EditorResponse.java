package com.seomeoki.wiki.dto;

// 편집자가 없거나 탈퇴했으면 응답에서 null로 두고 화면은 익명으로 표시한다
public record EditorResponse(Long id, String nickname, String profileImageUrl) {

    public static EditorResponse of(Long id, String nickname, String profileImageUrl, String status) {
        return id == null || "WITHDRAWN".equals(status) ? null : new EditorResponse(id, nickname, profileImageUrl);
    }
}
