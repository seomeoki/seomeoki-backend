package com.seomeoki.admin.dto;

import jakarta.validation.constraints.AssertTrue;

// status는 HIDDEN 또는 DELETED. 둘 중 하나는 있어야 한다
public record AdminPostRequest(AdminPostStatus status, Boolean pinned) {

    public enum AdminPostStatus { HIDDEN, DELETED }

    @AssertTrue(message = "status나 pinned 중 하나는 있어야 합니다")
    public boolean isAnyChange() {
        return status != null || pinned != null;
    }
}
