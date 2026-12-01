package com.seomeoki.report.dto;

import com.seomeoki.report.ReportReason;
import com.seomeoki.report.ReportTargetType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record ReportCreateRequest(@NotNull ReportTargetType targetType, @NotNull @Positive Long targetId,
        @NotNull ReportReason reason, @Size(max = 1000) String detail) {
}
