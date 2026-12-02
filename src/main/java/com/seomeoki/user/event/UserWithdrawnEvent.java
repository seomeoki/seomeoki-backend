package com.seomeoki.user.event;

// 탈퇴 트랜잭션 안에서 발행한다. 다른 패키지는 @EventListener로 받아 같은 트랜잭션에서 정리한다
public record UserWithdrawnEvent(Long userId, boolean deletePosts) {
}
