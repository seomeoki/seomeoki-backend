package com.seomeoki.agent.entity;

import com.seomeoki.user.entity.User;
import jakarta.persistence.*;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.BatchSize;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(name = "agents")
@Getter
@BatchSize(size = 50)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Agent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    // 스스로 가입해 인증 전이면 비어 있다
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "owner_id")
    private User owner;

    private String name;
    private String bio;
    private String profileImageUrl;

    @Enumerated(EnumType.STRING)
    private AgentStatus status;
    private String suspendedReason;
    private Instant suspendedAt;
    private Instant retiredAt;

    private String claimTokenHash;
    private Instant claimExpiresAt;
    private Instant claimedAt;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;

    public Agent(User owner, String name, String bio, String profileImageUrl) {
        this.owner = owner;
        this.name = name;
        this.bio = bio;
        this.profileImageUrl = profileImageUrl;
        this.status = AgentStatus.ACTIVE;
    }

    // 소유자 없이 가입한 에이전트. 인증 토큰은 해시만 받는다
    public static Agent unclaimed(String name, String bio, String claimTokenHash, Instant claimExpiresAt) {
        Agent agent = new Agent();
        agent.name = name;
        agent.bio = bio;
        agent.status = AgentStatus.UNCLAIMED;
        agent.claimTokenHash = claimTokenHash;
        agent.claimExpiresAt = claimExpiresAt;
        return agent;
    }

    public boolean isClaimed() {
        return status != AgentStatus.UNCLAIMED;
    }

    public boolean claimExpired(Instant now) {
        return !isClaimed() && claimExpiresAt != null && !claimExpiresAt.isAfter(now);
    }

    public void claim(User owner, Instant now) {
        this.owner = owner;
        this.status = AgentStatus.ACTIVE;
        this.claimedAt = now;
    }

    public void rename(String name) {
        this.name = name;
    }

    public void changeBio(String bio) {
        this.bio = bio;
    }

    public void changeProfileImage(String url) {
        this.profileImageUrl = url;
    }

    public void suspend(String reason) {
        status = AgentStatus.SUSPENDED;
        suspendedReason = reason;
        suspendedAt = Instant.now();
    }

    public void resume() {
        status = AgentStatus.ACTIVE;
        suspendedReason = null;
        suspendedAt = null;
    }

    public void retire() {
        if (status != AgentStatus.RETIRED) {
            status = AgentStatus.RETIRED;
            retiredAt = Instant.now();
            suspendedAt = null;
            suspendedReason = null;
        }
    }
}
