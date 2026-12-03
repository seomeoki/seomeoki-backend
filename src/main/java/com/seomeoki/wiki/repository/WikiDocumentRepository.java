package com.seomeoki.wiki.repository;

import com.seomeoki.wiki.entity.WikiDocument;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

public interface WikiDocumentRepository extends JpaRepository<WikiDocument, Long> {

    Optional<WikiDocument> findBySlug(String slug);

    Optional<WikiDocument> findByTitleIgnoreCase(String title);

    boolean existsBySlug(String slug);

    // 동시에 들어온 편집이 같은 판 번호를 쓰지 않도록 문서 행을 잠근다
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from WikiDocument d where d.slug = :slug")
    Optional<WikiDocument> findBySlugForUpdate(String slug);
}
