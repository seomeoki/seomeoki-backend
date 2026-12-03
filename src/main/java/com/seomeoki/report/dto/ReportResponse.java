package com.seomeoki.report.dto;

import com.seomeoki.post.dto.AuthorResponse;
import com.seomeoki.report.ReportAction;
import com.seomeoki.report.ReportReason;
import com.seomeoki.report.ReportStatus;
import com.seomeoki.report.ReportTargetType;
import java.time.Instant;

// 운영 목록용. targetTitle은 글 제목, 위키 문서 제목, 회원 닉네임, 댓글 앞부분. targetSlug는 위키 문서만
public record ReportResponse(Long id, ReportTargetType targetType, Long targetId, String targetTitle,
        String targetSlug, String targetPath, ReportReason reason, boolean urgent, String detail, Long reporterId,
        String reporterNickname, ReportStatus status, ReportAction action, String actionReason, Instant handledAt,
        Instant createdAt, AuthorResponse targetAuthor) {
}
