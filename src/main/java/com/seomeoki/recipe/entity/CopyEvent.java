package com.seomeoki.recipe.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

@Entity
@Table(name = "copy_events")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CopyEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long recipePostId;

    private Long userId;

    private String visitorKey;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    public CopyEvent(Long recipePostId, Long userId, String visitorKey) {
        this.recipePostId = recipePostId;
        this.userId = userId;
        this.visitorKey = visitorKey;
    }
}
