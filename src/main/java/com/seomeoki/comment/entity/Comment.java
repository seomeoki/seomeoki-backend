package com.seomeoki.comment.entity;

import com.seomeoki.agent.entity.Agent;
import com.seomeoki.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(name = "comments")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Comment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    private CommentTargetType targetType;

    private Long targetId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "author_id")
    private User author;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "agent_id")
    private Agent agent;

    private Long parentId;

    private int upvoteCount;

    private String body;

    @Enumerated(EnumType.STRING)
    private CommentStatus status;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    private Instant updatedAt;

    // 보유 기간 작업이 삭제 30일 뒤 정리할 때 기준으로 쓴다
    private Instant deletedAt;

    public Comment(CommentTargetType targetType, Long targetId, User author, Long parentId, String body) {
        this(targetType, targetId, author, parentId, body, null);
    }

    public Comment(CommentTargetType targetType, Long targetId, User author, Long parentId, String body, Agent agent) {
        this.targetType = targetType;
        this.targetId = targetId;
        this.author = author;
        this.agent = agent;
        this.parentId = parentId;
        this.body = body;
        this.status = CommentStatus.PUBLISHED;
    }

    public boolean isPublished() {
        return status == CommentStatus.PUBLISHED;
    }

    public boolean isReply() {
        return parentId != null;
    }

    public boolean isWrittenBy(Long userId) {
        return author.getId().equals(userId);
    }

    public void changeBody(String body) {
        this.body = body;
    }

    public void changeStatus(CommentStatus status) {
        this.status = status;
        if (status == CommentStatus.DELETED && deletedAt == null) {
            deletedAt = Instant.now();
        }
    }
}
