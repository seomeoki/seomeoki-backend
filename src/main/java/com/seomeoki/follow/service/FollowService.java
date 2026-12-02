package com.seomeoki.follow.service;

import com.seomeoki.common.ApiException;
import com.seomeoki.follow.repository.FollowRepository;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.entity.UserStatus;
import com.seomeoki.user.repository.UserRepository;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// UserService가 프로필에 팔로우 정보를 담으려고 이 서비스를 쓰므로 여기서는 UserRepository를 직접 쓴다
@Service
@Transactional
public class FollowService {

    private final FollowRepository followRepository;
    private final UserRepository userRepository;

    public FollowService(FollowRepository followRepository, UserRepository userRepository) {
        this.followRepository = followRepository;
        this.userRepository = userRepository;
    }

    // 이미 팔로우 중이면 그대로 둔다
    public void follow(Long followerId, String nickname) {
        Long followeeId = target(followerId, nickname);
        followRepository.insertIgnore(followerId, followeeId);
    }

    public void unfollow(Long followerId, String nickname) {
        followRepository.deleteByPair(followerId, target(followerId, nickname));
    }

    // 탈퇴한 회원의 팔로우와 팔로워 관계를 모두 지운다
    public void removeAllOf(Long userId) {
        followRepository.deleteAllOf(userId);
    }

    @Transactional(readOnly = true)
    public FollowStats stats(Long userId, Long viewerId) {
        boolean following = viewerId != null && followRepository.existsByFollowerIdAndFolloweeId(viewerId, userId);
        return new FollowStats(followRepository.countByFolloweeId(userId), followRepository.countByFollowerId(userId),
                following);
    }

    // 팔로잉 피드용. 회원이 팔로우하는 사람 id 목록
    @Transactional(readOnly = true)
    public List<Long> followeeIds(Long userId) {
        return followRepository.findFolloweeIds(userId);
    }

    private Long target(Long followerId, String nickname) {
        User target = userRepository.findByNicknameAndStatusNot(nickname, UserStatus.WITHDRAWN)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "회원을 찾을 수 없습니다"));
        if (target.getId().equals(followerId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CANNOT_FOLLOW_SELF", "자기 자신은 팔로우할 수 없습니다");
        }
        return target.getId();
    }

    public record FollowStats(long followerCount, long followingCount, boolean following) {
    }
}
