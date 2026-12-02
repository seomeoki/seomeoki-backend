package com.seomeoki.taxonomy.dto;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// 보낸 항목만 바꾼다
public record TaxonomyUpdateRequest(
        @Size(min = 1, max = 50) @Pattern(regexp = ".*\\S.*", message = "이름을 입력해 주세요") String name,
        Integer sortOrder,
        Boolean active) {
}
