package com.seomeoki.notification.dto;

import jakarta.validation.constraints.Size;
import java.util.List;

// ids가 비어 있으면 전체를 읽음 처리한다
public record ReadRequest(@Size(max = 100) List<Long> ids) {
}
