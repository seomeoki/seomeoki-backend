package com.seomeoki.user.dto;

import jakarta.validation.constraints.NotNull;

public record WithdrawRequest(@NotNull(message = "글 처리 방법을 골라 주세요") PostHandling postHandling) {

    // DELETE 글 삭제, ANONYMIZE 작성자를 익명으로 바꿔 남김
    public enum PostHandling {
        DELETE, ANONYMIZE
    }
}
