package com.seomeoki.follow.service;

import com.seomeoki.common.ApiException;
import com.seomeoki.follow.repository.FollowRepository;
import com.seomeoki.notification.NotificationTargetType;
import com.seomeoki.notification.NotificationType;
import com.seomeoki.notification.service.NotificationService;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.entity.UserStatus;
import com.seomeoki.user.repository.UserRepository;
import com.seomeoki.common.CursorPage;
import com.seomeoki.follow.dto.PersonResponse;
import com.seomeoki.follow.entity.Follow;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.data.domain.Limit;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

// UserService가 프로필에 팔로우 정보를 담으려고 이 서비스를 쓰므로 여기서는 UserRepository를 직접 쓴다
@Service
@Transactional
public class FollowService {

    private final FollowRepository followRepository;
    private final UserRepository userRepository;
    private final NotificationService notificationService;

    public FollowService(FollowRepository followRepository, UserRepository userRepository,
            NotificationService notificationService) {
        this.followRepository = followRepository;
        this.userRepository = userRepository;
        this.notificationService = notificationService;
    }

    // 이미 팔로우 중이면 그대로 둔다
    public void follow(Long followerId, String nickname) {
        Long followeeId = target(followerId, nickname);
        // 새로 팔로우한 경우에만 알린다. 취소 뒤 다시 팔로우하면 기존 알림이 맨 위로 올라간다
        if (followRepository.insertIgnore(followerId, followeeId) > 0) {
            notificationService.notify(followeeId, NotificationType.NEW_FOLLOWER, followerId,
                    NotificationTargetType.USER, followerId);
        }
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

    @Transactional(readOnly = true)
    public CursorPage<PersonResponse> followers(Long userId, Long viewerId, Long cursor, int size) {
        return page(followRepository.findFollowers(userId, cursor, Limit.of(size + 1)), Follow::getFollowerId,
                viewerId, size);
    }

    @Transactional(readOnly = true)
    public CursorPage<PersonResponse> following(Long userId, Long viewerId, Long cursor, int size) {
        return page(followRepository.findFollowing(userId, cursor, Limit.of(size + 1)), Follow::getFolloweeId,
                viewerId, size);
    }

    // 회원 id 목록을 사람 카드로 바꾼다. 받은 순서를 지키고 탈퇴 회원은 뺀다
    @Transactional(readOnly = true)
    public List<PersonResponse> people(List<Long> userIds, Long viewerId) {
        if (userIds.isEmpty()) {
            return List.of();
        }
        Map<Long, User> users = userRepository.findAllById(userIds).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        Set<Long> followed = viewerId == null ? Set.of()
                : new HashSet<>(followRepository.findFolloweeIdsAmong(viewerId, userIds));
        return userIds.stream().map(users::get)
                .filter(u -> u != null && !u.isWithdrawn())
                .map(u -> PersonResponse.from(u, followed.contains(u.getId())))
                .toList();
    }

    private CursorPage<PersonResponse> page(List<Follow> rows, Function<Follow, Long> person, Long viewerId,
            int size) {
        CursorPage<Follow> follows = CursorPage.of(rows, size, f -> String.valueOf(f.getId()));
        return new CursorPage<>(people(follows.items().stream().map(person).toList(), viewerId),
                follows.nextCursor());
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
