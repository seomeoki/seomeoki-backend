package com.seomeoki.search.controller;

import com.seomeoki.post.entity.PostType;
import com.seomeoki.search.SearchScope;
import com.seomeoki.search.dto.SearchResponse;
import com.seomeoki.search.service.SearchService;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/search")
public class SearchController {

    private final SearchService searchService;

    public SearchController(SearchService searchService) {
        this.searchService = searchService;
    }

    @GetMapping
    public SearchResponse search(@RequestParam @NotBlank @Size(max = 100) String q,
            @RequestParam(defaultValue = "ALL") SearchScope scope,
            @RequestParam(required = false) PostType type,
            @RequestParam(required = false) String topic,
            @RequestParam(required = false) String tool,
            @RequestParam(required = false) Long cursor,
            @RequestParam(defaultValue = "20") @Min(1) @Max(50) int size) {
        return searchService.search(q, scope, type, topic, tool, cursor, size);
    }
}
