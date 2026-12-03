package com.seomeoki.user.service;

import com.seomeoki.auth.repository.SocialAccountRepository;
import com.seomeoki.common.ApiException;
import com.seomeoki.file.service.FileService;
import com.seomeoki.follow.service.FollowService;
import com.seomeoki.taxonomy.service.TaxonomyService;
import com.seomeoki.user.dto.OnboardingRequest;
import com.seomeoki.user.dto.ProfileResponse;
import com.seomeoki.user.dto.ProfileUpdateRequest;
import com.seomeoki.user.dto.WithdrawRequest;
import com.seomeoki.user.entity.User;
import com.seomeoki.user.entity.UserRole;
import com.seomeoki.user.entity.UserStatus;
import com.seomeoki.user.repository.UserRepository;
import com.seomeoki.follow.dto.PersonResponse;
import com.seomeoki.post.dto.AuthorResponse;
import com.seomeoki.post.service.PostService;
import com.seomeoki.user.repository.RecommendationRepository;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Limit;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional
public class UserService {

    // users 아래 고정 경로와 겹치는 이름
    private static final int RECOMMEND_SIZE = 10;
    private static final int MENTION_SIZE = 8;

    private static final Set<String> RESERVED_NICKNAMES = Set.of("me", "recommended", "admin");

    private final UserRepository userRepository;
    private final TaxonomyService taxonomyService;
    private final FollowService followService;
    private final SocialAccountRepository socialAccountRepository;
    private final PostService postService;
    private final RecommendationRepository recommendationRepository;
    private final FileService fileService;

    public UserService(UserRepository userRepository, TaxonomyService taxonomyService, FollowService followService,
            SocialAccountRepository socialAccountRepository, PostService postService,
            RecommendationRepository recommendationRepository, FileService fileService) {
        this.recommendationRepository = recommendationRepository;
        this.fileService = fileService;
        this.userRepository = userRepository;
        this.taxonomyService = taxonomyService;
        this.followService = followService;
        this.socialAccountRepository = socialAccountRepository;
        this.postService = postService;
    }

    // 회원 행은 글과 위키 이력이 참조하므로 남기고 개인 정보만 지운다
    // 소셜 계정 연결을 지우므로 같은 계정으로 다시 로그인하면 새 회원이 된다
    public void withdraw(Long userId, WithdrawRequest request) {
        User user = getNotWithdrawn(userId);
        user.withdraw();
        socialAccountRepository.deleteByUserId(userId);
        followService.removeAllOf(userId);
        // 익명을 고르면 글은 남고 작성자 표시만 탈퇴 회원으로 바뀐다
        if (request.postHandling() == WithdrawRequest.PostHandling.DELETE) {
            postService.deleteAllByAuthor(userId);
        }
    }

    public ProfileResponse onboard(Long userId, OnboardingRequest request) {
        User user = getActiveUser(userId);
        checkNicknameFree(request.nickname(), userId);
        user.onboard(request.nickname(), taxonomyService.activeTopics(request.topicIds()),
                taxonomyService.activeTools(request.toolIds()));
        return profile(user, userId);
    }

    public ProfileResponse updateProfile(Long userId, ProfileUpdateRequest request) {
        User user = getActiveUser(userId);
        if (!user.isOnboarded()) {
            throw new ApiException(HttpStatus.CONFLICT, "ONBOARDING_REQUIRED", "온보딩을 먼저 마쳐 주세요");
        }
        if (request.nickname() != null) {
            checkNicknameFree(request.nickname(), userId);
            user.changeNickname(request.nickname());
        }
        if (request.bio() != null) {
            user.changeBio(request.bio().isBlank() ? null : request.bio());
        }
        if (request.profileImageUrl() != null) {
            String url = request.profileImageUrl().isBlank() ? null : request.profileImageUrl();
            // 지금 쓰는 사진을 그대로 보내는 경우는 다시 확인하지 않는다
            if (url != null && !url.equals(user.getProfileImageUrl()) && !fileService.ownsUploadedImage(userId, url)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_IMAGE_URL", "업로드한 이미지만 넣을 수 있습니다");
            }
            user.changeProfileImageUrl(url);
        }
        if (request.topicIds() != null) {
            user.changeTopics(taxonomyService.activeTopics(request.topicIds()));
        }
        if (request.toolIds() != null) {
            user.changeTools(taxonomyService.activeTools(request.toolIds()));
        }
        return profile(user, userId);
    }

    @Transactional(readOnly = true)
    public ProfileResponse getProfile(String nickname, Long viewerId) {
        return profile(getByNickname(nickname), viewerId);
    }

    private ProfileResponse profile(User user, Long viewerId) {
        return ProfileResponse.from(user, followService.stats(user.getId(), viewerId));
    }

    // 다른 패키지용. 탈퇴하지 않은 회원을 닉네임으로 찾는다
    @Transactional(readOnly = true)
    public User getByNickname(String nickname) {
        return userRepository.findByNicknameAndStatusNot(nickname, UserStatus.WITHDRAWN)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "회원을 찾을 수 없습니다"));
    }

    @Transactional(readOnly = true)
    public List<PersonResponse> recommended(Long viewerId) {
        return followService.people(recommendationRepository.recommend(viewerId == null ? -1 : viewerId,
                RECOMMEND_SIZE), viewerId);
    }

    // 멘션 후보. like 특수문자는 글자 그대로 찾는다
    @Transactional(readOnly = true)
    public List<AuthorResponse> mentionCandidates(String q) {
        String prefix = q.strip().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
        return userRepository.findMentionCandidates(prefix, Limit.of(MENTION_SIZE)).stream()
                .map(AuthorResponse::from).toList();
    }

    // 멘션 알림용. 탈퇴 회원은 빠진다
    @Transactional(readOnly = true)
    public Map<String, Long> findIdsByNicknames(Collection<String> nicknames) {
        if (nicknames.isEmpty()) {
            return Map.of();
        }
        return userRepository.findByNicknameInAndStatusNot(nicknames, UserStatus.WITHDRAWN).stream()
                .collect(Collectors.toMap(User::getNickname, User::getId));
    }

    @Transactional(readOnly = true)
    public boolean isAdmin(Long userId) {
        // 제한된 운영자는 운영자로 보지 않는다
        return userRepository.findById(userId)
                .map(User::hasAdminAccess).orElse(false);
    }

    // 운영 계정 제한. 운영자는 제한할 수 없다
    public void restrict(Long userId, String reason) {
        User user = getNotWithdrawn(userId);
        if (user.getRole() == UserRole.ADMIN) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CANNOT_RESTRICT_ADMIN", "운영자는 제한할 수 없습니다");
        }
        user.restrict(reason);
    }

    public void unrestrict(Long userId) {
        getNotWithdrawn(userId).unrestrict();
    }

    private User getActiveUser(Long userId) {
        User user = getNotWithdrawn(userId);
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "권한이 없습니다");
        }
        return user;
    }

    private User getNotWithdrawn(Long userId) {
        return userRepository.findById(userId).filter(u -> !u.isWithdrawn())
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "USER_NOT_FOUND", "회원을 찾을 수 없습니다"));
    }

    private void checkNicknameFree(String nickname, Long userId) {
        if (RESERVED_NICKNAMES.contains(nickname.toLowerCase())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "NICKNAME_RESERVED", "쓸 수 없는 닉네임입니다");
        }
        if (userRepository.existsByNicknameAndIdNot(nickname, userId)) {
            throw new ApiException(HttpStatus.CONFLICT, "NICKNAME_TAKEN", "이미 쓰고 있는 닉네임입니다");
        }
    }
}
