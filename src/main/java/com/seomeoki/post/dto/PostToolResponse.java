package com.seomeoki.post.dto;

import com.seomeoki.post.entity.PostTool;
import com.seomeoki.taxonomy.dto.TaxonomyItem;
import java.util.List;
import java.util.Map;

// 운영자가 도구를 비활성으로 바꾸면 slug와 name은 비어 있을 수 있다
public record PostToolResponse(Long id, String slug, String name, String modelName) {

    public static List<PostToolResponse> list(List<PostTool> tools, Map<Long, TaxonomyItem> names) {
        return tools.stream().map(t -> {
            TaxonomyItem item = names.get(t.toolId());
            return new PostToolResponse(t.toolId(), item == null ? null : item.slug(),
                    item == null ? null : item.name(), t.modelName());
        }).toList();
    }
}
