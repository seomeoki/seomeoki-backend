package com.seomeoki.wiki.entity;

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
@Table(name = "wiki_revisions")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WikiRevision {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Long documentId;

    private Long editorId;

    private int revisionNo;

    private String body;

    private String summary;

    private Integer revertedFrom;

    @CreationTimestamp
    @Column(updatable = false)
    private Instant createdAt;

    public static WikiRevision of(Long documentId, Long editorId, int revisionNo, String body, String summary,
            Integer revertedFrom) {
        WikiRevision r = new WikiRevision();
        r.documentId = documentId;
        r.editorId = editorId;
        r.revisionNo = revisionNo;
        r.body = body;
        r.summary = summary;
        r.revertedFrom = revertedFrom;
        return r;
    }
}
