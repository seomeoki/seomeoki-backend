package com.seomeoki.tried.entity;

import com.seomeoki.user.entity.User;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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

@Entity
@Table(name = "tried")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Tried {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long recipePostId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private User user;

    private boolean success;

    private Long toolId;

    private String note;

    private String imageUrl;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    public boolean isWrittenBy(Long userId) {
        return user.getId().equals(userId);
    }

    public void update(boolean success, Long toolId, String note, String imageUrl) {
        this.success = success;
        this.toolId = toolId;
        this.note = note;
        this.imageUrl = imageUrl;
    }

    public Tried(Long recipePostId, User user, boolean success, Long toolId, String note, String imageUrl) {
        this.recipePostId = recipePostId;
        this.user = user;
        this.success = success;
        this.toolId = toolId;
        this.note = note;
        this.imageUrl = imageUrl;
    }
}
