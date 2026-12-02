package com.seomeoki.taxonomy.dto;

import com.seomeoki.taxonomy.entity.Tool;
import com.seomeoki.taxonomy.entity.Topic;

// 주제와 도구 공통 응답
public record TaxonomyItem(Long id, String slug, String name) {

    public static TaxonomyItem from(Topic topic) {
        return new TaxonomyItem(topic.getId(), topic.getSlug(), topic.getName());
    }

    public static TaxonomyItem from(Tool tool) {
        return new TaxonomyItem(tool.getId(), tool.getSlug(), tool.getName());
    }
}
