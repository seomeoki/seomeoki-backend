package com.seomeoki.wiki.entity;

import com.seomeoki.wiki.WikiKind;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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
@Table(name = "wiki_documents")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WikiDocument {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String slug;

    private String title;

    @Enumerated(EnumType.STRING)
    private WikiKind kind;

    private int currentRevisionNo;

    private boolean locked;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    private Instant updatedAt;

    public static WikiDocument create(String slug, String title, WikiKind kind) {
        WikiDocument doc = new WikiDocument();
        doc.slug = slug;
        doc.title = title;
        doc.kind = kind;
        doc.updatedAt = Instant.now();
        return doc;
    }

    // 새 판 번호를 돌려준다. 호출 전에 문서 행을 잠가야 한다
    public int nextRevision() {
        currentRevisionNo++;
        updatedAt = Instant.now();
        return currentRevisionNo;
    }

    public void lock(boolean locked) {
        this.locked = locked;
    }
}
