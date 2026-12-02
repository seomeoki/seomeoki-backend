package com.seomeoki.taxonomy.service;

import com.seomeoki.common.ApiException;
import com.seomeoki.taxonomy.dto.TaxonomyItem;
import com.seomeoki.taxonomy.entity.Tool;
import com.seomeoki.taxonomy.entity.Topic;
import com.seomeoki.taxonomy.repository.ToolRepository;
import com.seomeoki.taxonomy.repository.TopicRepository;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class TaxonomyService {

    private final TopicRepository topicRepository;
    private final ToolRepository toolRepository;

    public TaxonomyService(TopicRepository topicRepository, ToolRepository toolRepository) {
        this.topicRepository = topicRepository;
        this.toolRepository = toolRepository;
    }

    public List<TaxonomyItem> topics() {
        return topicRepository.findByActiveTrueOrderBySortOrderAscIdAsc().stream().map(TaxonomyItem::from).toList();
    }

    public List<TaxonomyItem> tools() {
        return toolRepository.findByActiveTrueOrderBySortOrderAscIdAsc().stream().map(TaxonomyItem::from).toList();
    }

    // 다른 패키지에서 입력받은 주제 id를 검증할 때 쓴다. 없거나 비활성이면 400
    public List<Topic> activeTopics(Collection<Long> ids) {
        List<Topic> found = topicRepository.findByIdInAndActiveTrue(ids);
        if (found.size() != new HashSet<>(ids).size()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "TOPIC_NOT_FOUND", "선택할 수 없는 주제가 있습니다");
        }
        return found;
    }

    public List<Tool> activeTools(Collection<Long> ids) {
        List<Tool> found = toolRepository.findByIdInAndActiveTrue(ids);
        if (found.size() != new HashSet<>(ids).size()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "TOOL_NOT_FOUND", "선택할 수 없는 도구가 있습니다");
        }
        return found;
    }
}
