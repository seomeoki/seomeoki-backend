package com.seomeoki.user.entity;

import com.seomeoki.taxonomy.entity.Tool;
import com.seomeoki.taxonomy.entity.Topic;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.JoinTable;
import jakarta.persistence.ManyToMany;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

@Entity
@Table(name = "users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 온보딩 전에는 비어 있다
    private String nickname;

    private String bio;

    private String profileImageUrl;

    @Enumerated(EnumType.STRING)
    private UserRole role;

    @Enumerated(EnumType.STRING)
    private UserStatus status;

    private Instant onboardedAt;

    // 가입 동의 시각
    private Instant agreedAt;

    private String restrictedReason;

    // 가입 동의한 약관 버전과 만 14세 이상 확인
    private String termsVersion;

    private Boolean ageConfirmed;

    private Instant restrictedAt;

    private Instant withdrawnAt;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    @ManyToMany
    @JoinTable(name = "user_topics", joinColumns = @JoinColumn(name = "user_id"),
            inverseJoinColumns = @JoinColumn(name = "topic_id"))
    private Set<Topic> topics = new HashSet<>();

    @ManyToMany
    @JoinTable(name = "user_tools", joinColumns = @JoinColumn(name = "user_id"),
            inverseJoinColumns = @JoinColumn(name = "tool_id"))
    private Set<Tool> tools = new HashSet<>();

    public static User newMember() {
        User user = new User();
        user.role = UserRole.MEMBER;
        user.status = UserStatus.ACTIVE;
        return user;
    }

    public boolean isOnboarded() {
        return onboardedAt != null && agreedAt != null;
    }

    public boolean canWrite() {
        return status == UserStatus.ACTIVE && isOnboarded();
    }

    public boolean hasAdminAccess() {
        return canWrite() && role == UserRole.ADMIN;
    }

    public boolean isWithdrawn() {
        return status == UserStatus.WITHDRAWN;
    }

    public void onboard(String nickname, Collection<Topic> topics, Collection<Tool> tools) {
        this.nickname = nickname;
        changeTopics(topics);
        changeTools(tools);
        if (onboardedAt == null) {
            onboardedAt = Instant.now();
        }
        if (agreedAt == null) {
            agreedAt = Instant.now();
        }
    }

    // 보낸 값만 기록한다. 다른 약관 버전에 다시 동의하면 그 시각을 동의 시각으로 남긴다
    public void recordConsent(String termsVersion, Boolean ageConfirmed) {
        if (termsVersion != null && !termsVersion.equals(this.termsVersion)) {
            this.termsVersion = termsVersion;
            this.agreedAt = Instant.now();
        }
        if (ageConfirmed != null) {
            this.ageConfirmed = ageConfirmed;
        }
    }

    public void changeNickname(String nickname) {
        this.nickname = nickname;
    }

    public void changeBio(String bio) {
        this.bio = bio;
    }

    public void changeProfileImageUrl(String profileImageUrl) {
        this.profileImageUrl = profileImageUrl;
    }

    public void changeTopics(Collection<Topic> topics) {
        this.topics.clear();
        this.topics.addAll(topics);
    }

    public void changeTools(Collection<Tool> tools) {
        this.tools.clear();
        this.tools.addAll(tools);
    }

    // 프로필 정보를 지우고 탈퇴 상태로 바꾼다. 닉네임은 다른 사람이 다시 쓸 수 있다
    public void withdraw() {
        status = UserStatus.WITHDRAWN;
        withdrawnAt = Instant.now();
        nickname = null;
        bio = null;
        profileImageUrl = null;
        topics.clear();
        tools.clear();
    }

    public void restrict(String reason) {
        if (status != UserStatus.RESTRICTED) {
            restrictedAt = Instant.now();
        }
        status = UserStatus.RESTRICTED;
        restrictedReason = reason;
    }

    public void unrestrict() {
        status = UserStatus.ACTIVE;
        restrictedReason = null;
        restrictedAt = null;
    }

    public void changeStatus(UserStatus status) {
        this.status = status;
    }

    public void changeRole(UserRole role) {
        this.role = role;
    }
}
