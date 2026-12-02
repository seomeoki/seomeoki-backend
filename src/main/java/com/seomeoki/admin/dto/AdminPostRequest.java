package com.seomeoki.admin.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Size;

// status나 pinned 중 하나는 있어야 한다. PUBLISHED는 숨긴 글을 되살린다. reason은 숨김 사유로 저장하고 작성자 알림에 담는다
public record AdminPostRequest(AdminPostStatus status, Boolean pinned, @Size(max = 500) String reason) {

    public enum AdminPostStatus { HIDDEN, DELETED, PUBLISHED }

    @AssertTrue(message = "status나 pinned 중 하나는 있어야 합니다")
    public boolean isAnyChange() {
        return status != null || pinned != null;
    }
}
