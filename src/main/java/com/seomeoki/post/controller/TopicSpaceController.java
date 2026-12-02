package com.seomeoki.post.controller;

import com.seomeoki.post.dto.TopicSpaceResponse;
import com.seomeoki.post.service.TopicSpaceService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class TopicSpaceController {

    private final TopicSpaceService topicSpaceService;

    @GetMapping("/api/v1/topics/{slug}")
    public TopicSpaceResponse get(@PathVariable String slug) {
        return topicSpaceService.get(slug);
    }
}
