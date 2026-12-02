package com.seomeoki.post.entity;

import jakarta.persistence.Embeddable;

// 글에 쓴 도구 하나와 그 도구로 쓴 모델 이름
@Embeddable
public record PostTool(Long toolId, String modelName) {
}
