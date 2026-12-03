package com.seomeoki.taxonomy.controller;

import com.seomeoki.auth.LoginUser;
import com.seomeoki.taxonomy.dto.TaxonomyItem;
import com.seomeoki.taxonomy.dto.ToolRequestInput;
import com.seomeoki.taxonomy.dto.ToolRequestResponse;
import com.seomeoki.taxonomy.service.TaxonomyService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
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

    @PostMapping("/tool-requests")
    @ResponseStatus(HttpStatus.CREATED)
    public ToolRequestResponse requestTool(@AuthenticationPrincipal LoginUser user,
            @Valid @RequestBody ToolRequestInput input) {
        return taxonomyService.requestTool(user.id(), input.name());
    }
}
