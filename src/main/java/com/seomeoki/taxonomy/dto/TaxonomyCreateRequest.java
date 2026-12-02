package com.seomeoki.taxonomy.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// slug는 프론트 주소에 쓰이므로 만든 뒤에는 바꾸지 않는다
public record TaxonomyCreateRequest(
        @NotBlank
        @Size(max = 50)
        @Pattern(regexp = "^[a-z0-9]+(-[a-z0-9]+)*$", message = "slug는 영문 소문자, 숫자, 하이픈만 쓸 수 있습니다")
        String slug,
        @NotBlank @Size(max = 50) String name,
        Integer sortOrder) {
}
