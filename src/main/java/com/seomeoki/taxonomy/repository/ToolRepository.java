package com.seomeoki.taxonomy.repository;

import com.seomeoki.taxonomy.entity.Tool;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ToolRepository extends JpaRepository<Tool, Long> {

    List<Tool> findByActiveTrueOrderBySortOrderAscIdAsc();

    List<Tool> findAllByOrderBySortOrderAscIdAsc();

    boolean existsBySlug(String slug);

    List<Tool> findByIdInAndActiveTrue(Collection<Long> ids);
}
