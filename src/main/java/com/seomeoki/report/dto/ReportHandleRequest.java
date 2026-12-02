package com.seomeoki.report.dto;

import com.seomeoki.report.ReportAction;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// 기각이 아니면 작성자에게 알릴 사유가 필요하다
public record ReportHandleRequest(@NotNull ReportAction action, @Size(max = 500) String actionReason) {
}
