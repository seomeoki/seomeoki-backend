package com.seomeoki.taxonomy.repository;

import com.seomeoki.taxonomy.entity.Topic;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TopicRepository extends JpaRepository<Topic, Long> {

    List<Topic> findByActiveTrueOrderBySortOrderAscIdAsc();

    List<Topic> findAllByOrderBySortOrderAscIdAsc();

    boolean existsBySlug(String slug);

    List<Topic> findByIdInAndActiveTrue(Collection<Long> ids);
}
