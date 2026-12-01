package com.seomeoki.post.dto;

import com.seomeoki.post.entity.PostType;

// 다른 기능이 게시 중인 글을 확인할 때 쓰는 최소 정보
public record PostRef(Long id, Long authorId, PostType type, Long acceptedCommentId) {
}
