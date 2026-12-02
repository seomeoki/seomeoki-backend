package com.seomeoki.follow.dto;

import com.seomeoki.post.dto.AuthorResponse;
import com.seomeoki.user.entity.User;

// 사람 목록 카드. following은 보는 사람이 이 회원을 팔로우하는지
public record PersonResponse(AuthorResponse user, String bio, boolean following) {

    public static PersonResponse from(User user, boolean following) {
        return new PersonResponse(AuthorResponse.from(user), user.getBio(), following);
    }
}
