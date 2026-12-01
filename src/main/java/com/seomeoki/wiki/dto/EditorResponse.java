package com.seomeoki.wiki.dto;

// 글 작성자 응답과 같은 모양. 탈퇴한 편집자는 id와 프로필을 비우고 withdrawn만 표시한다
public record EditorResponse(Long id, String nickname, String profileImageUrl, boolean withdrawn) {

    // 편집자 기록이 없으면 null
    public static EditorResponse of(Long id, String nickname, String profileImageUrl, String status) {
        if (id == null) {
            return null;
        }
        if ("WITHDRAWN".equals(status)) {
            return new EditorResponse(null, null, null, true);
        }
        return new EditorResponse(id, nickname, profileImageUrl, false);
    }
}
