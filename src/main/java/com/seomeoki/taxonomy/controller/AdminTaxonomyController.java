package com.seomeoki.taxonomy.controller;

import com.seomeoki.common.CursorPage;
import com.seomeoki.taxonomy.dto.AdminTaxonomyItem;
import com.seomeoki.taxonomy.dto.TaxonomyCreateRequest;
import com.seomeoki.taxonomy.dto.TaxonomyUpdateRequest;
import com.seomeoki.taxonomy.dto.ToolRequestResponse;
import com.seomeoki.taxonomy.service.TaxonomyService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

// 운영자 확인은 SecurityConfig의 /api/v1/admin 규칙이 맡는다
@RestController
@RequestMapping("/api/v1/admin")
public class AdminTaxonomyController {

    private final TaxonomyService taxonomyService;

    public AdminTaxonomyController(TaxonomyService taxonomyService) {
        this.taxonomyService = taxonomyService;
    }

    @GetMapping("/topics")
    public List<AdminTaxonomyItem> topics() {
        return taxonomyService.allTopics();
    }

    @PostMapping("/topics")
    @ResponseStatus(HttpStatus.CREATED)
    public AdminTaxonomyItem createTopic(@Valid @RequestBody TaxonomyCreateRequest request) {
        return taxonomyService.createTopic(request);
    }

    @PatchMapping("/topics/{id}")
    public AdminTaxonomyItem updateTopic(@PathVariable Long id, @Valid @RequestBody TaxonomyUpdateRequest request) {
        return taxonomyService.updateTopic(id, request);
    }

    @GetMapping("/tools")
    public List<AdminTaxonomyItem> tools() {
        return taxonomyService.allTools();
    }

    @GetMapping("/tool-requests")
    public CursorPage<ToolRequestResponse> toolRequests(@RequestParam(required = false) Long cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return taxonomyService.toolRequests(cursor, size);
    }

    @PostMapping("/tools")
    @ResponseStatus(HttpStatus.CREATED)
    public AdminTaxonomyItem createTool(@Valid @RequestBody TaxonomyCreateRequest request) {
        return taxonomyService.createTool(request);
    }

    @PatchMapping("/tools/{id}")
    public AdminTaxonomyItem updateTool(@PathVariable Long id, @Valid @RequestBody TaxonomyUpdateRequest request) {
        return taxonomyService.updateTool(id, request);
    }
}
