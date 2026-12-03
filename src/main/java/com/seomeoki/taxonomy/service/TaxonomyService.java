package com.seomeoki.taxonomy.service;

import com.seomeoki.common.ApiException;
import com.seomeoki.common.CursorPage;
import com.seomeoki.taxonomy.dto.AdminTaxonomyItem;
import com.seomeoki.taxonomy.dto.TaxonomyCreateRequest;
import com.seomeoki.taxonomy.dto.TaxonomyItem;
import com.seomeoki.taxonomy.dto.TaxonomyUpdateRequest;
import com.seomeoki.taxonomy.dto.ToolRequestResponse;
import com.seomeoki.taxonomy.entity.Tool;
import com.seomeoki.taxonomy.entity.Topic;
import com.seomeoki.taxonomy.repository.ToolRepository;
import com.seomeoki.taxonomy.repository.ToolRequestRepository;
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
    private final ToolRequestRepository toolRequestRepository;

    public TaxonomyService(TopicRepository topicRepository, ToolRepository toolRepository,
            ToolRequestRepository toolRequestRepository) {
        this.topicRepository = topicRepository;
        this.toolRepository = toolRepository;
        this.toolRequestRepository = toolRequestRepository;
    }

    @Transactional
    public ToolRequestResponse requestTool(Long requesterId, String name) {
        return toolRequestRepository.save(requesterId, name.strip());
    }

    public CursorPage<ToolRequestResponse> toolRequests(Long cursor, int size) {
        return CursorPage.of(toolRequestRepository.findPage(cursor == null ? Long.MAX_VALUE : cursor, size + 1),
                size, item -> String.valueOf(item.id()));
    }

    public List<TaxonomyItem> topics() {
        return topicRepository.findByActiveTrueOrderBySortOrderAscIdAsc().stream().map(TaxonomyItem::from).toList();
    }

    public List<TaxonomyItem> tools() {
        return toolRepository.findByActiveTrueOrderBySortOrderAscIdAsc().stream().map(TaxonomyItem::from).toList();
    }

    public List<AdminTaxonomyItem> allTopics() {
        return topicRepository.findAllByOrderBySortOrderAscIdAsc().stream().map(AdminTaxonomyItem::from).toList();
    }

    public List<AdminTaxonomyItem> allTools() {
        return toolRepository.findAllByOrderBySortOrderAscIdAsc().stream().map(AdminTaxonomyItem::from).toList();
    }

    @Transactional
    public AdminTaxonomyItem createTopic(TaxonomyCreateRequest request) {
        if (topicRepository.existsBySlug(request.slug())) {
            throw slugTaken();
        }
        Topic topic = new Topic(request.slug(), request.name().strip(), orZero(request.sortOrder()));
        return AdminTaxonomyItem.from(topicRepository.save(topic));
    }

    @Transactional
    public AdminTaxonomyItem updateTopic(Long id, TaxonomyUpdateRequest request) {
        Topic topic = topicRepository.findById(id).orElseThrow(() -> notFound("TOPIC_NOT_FOUND"));
        topic.update(request.name(), request.sortOrder(), request.active());
        return AdminTaxonomyItem.from(topic);
    }

    @Transactional
    public AdminTaxonomyItem createTool(TaxonomyCreateRequest request) {
        if (toolRepository.existsBySlug(request.slug())) {
            throw slugTaken();
        }
        Tool tool = new Tool(request.slug(), request.name().strip(), orZero(request.sortOrder()));
        return AdminTaxonomyItem.from(toolRepository.save(tool));
    }

    @Transactional
    public AdminTaxonomyItem updateTool(Long id, TaxonomyUpdateRequest request) {
        Tool tool = toolRepository.findById(id).orElseThrow(() -> notFound("TOOL_NOT_FOUND"));
        tool.update(request.name(), request.sortOrder(), request.active());
        return AdminTaxonomyItem.from(tool);
    }

    private static int orZero(Integer value) {
        return value == null ? 0 : value;
    }

    private static ApiException slugTaken() {
        return new ApiException(HttpStatus.CONFLICT, "SLUG_TAKEN", "이미 쓰고 있는 slug입니다");
    }

    private static ApiException notFound(String code) {
        return new ApiException(HttpStatus.NOT_FOUND, code, "항목을 찾을 수 없습니다");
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
