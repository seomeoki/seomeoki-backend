package com.seomeoki.taxonomy.controller;

import com.seomeoki.taxonomy.dto.TaxonomyItem;
import com.seomeoki.taxonomy.service.TaxonomyService;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
public class TaxonomyController {

    private final TaxonomyService taxonomyService;

    public TaxonomyController(TaxonomyService taxonomyService) {
        this.taxonomyService = taxonomyService;
    }

    @GetMapping("/topics")
    public List<TaxonomyItem> topics() {
        return taxonomyService.topics();
    }

    @GetMapping("/tools")
    public List<TaxonomyItem> tools() {
        return taxonomyService.tools();
    }
}
