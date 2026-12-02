package com.seomeoki.wiki.repository;

import com.seomeoki.wiki.entity.WikiRevision;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WikiRevisionRepository extends JpaRepository<WikiRevision, Long> {

    Optional<WikiRevision> findByDocumentIdAndRevisionNo(Long documentId, int revisionNo);
}
