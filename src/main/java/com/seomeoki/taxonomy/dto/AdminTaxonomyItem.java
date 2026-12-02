package com.seomeoki.taxonomy.dto;

import com.seomeoki.taxonomy.entity.Tool;
import com.seomeoki.taxonomy.entity.Topic;

// 운영 화면용. 비활성 항목도 포함한다
public record AdminTaxonomyItem(Long id, String slug, String name, int sortOrder, boolean active) {

    public static AdminTaxonomyItem from(Topic t) {
        return new AdminTaxonomyItem(t.getId(), t.getSlug(), t.getName(), t.getSortOrder(), t.isActive());
    }

    public static AdminTaxonomyItem from(Tool t) {
        return new AdminTaxonomyItem(t.getId(), t.getSlug(), t.getName(), t.getSortOrder(), t.isActive());
    }
}
