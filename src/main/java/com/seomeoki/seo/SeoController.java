package com.seomeoki.seo;

import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

// 글, 위키 문서, 프로필, 주제별 공간 주소에 메타 태그를 채운 index.html을 내려준다. 화면은 프론트엔드가 그린다
@RestController
public class SeoController {

    private static final MediaType HTML = new MediaType("text", "html", java.nio.charset.StandardCharsets.UTF_8);

    private final SeoService seoService;

    public SeoController(SeoService seoService) {
        this.seoService = seoService;
    }

    @GetMapping("/posts/{id}")
    public ResponseEntity<String> post(@PathVariable String id) {
        return page(seoService.post(id));
    }

    @GetMapping("/wiki/{slug}")
    public ResponseEntity<String> wiki(@PathVariable String slug) {
        return page(seoService.wiki(slug));
    }

    @GetMapping("/users/{nickname}")
    public ResponseEntity<String> user(@PathVariable String nickname) {
        return page(seoService.user(nickname));
    }

    @GetMapping("/topics/{slug}")
    public ResponseEntity<String> topic(@PathVariable String slug) {
        return page(seoService.topic(slug));
    }

    @GetMapping(value = "/sitemap.xml", produces = MediaType.APPLICATION_XML_VALUE)
    public String sitemap() {
        return seoService.sitemap();
    }

    @GetMapping(value = "/robots.txt", produces = MediaType.TEXT_PLAIN_VALUE)
    public String robots() {
        return seoService.robots();
    }

    // 없는 대상이어도 화면은 프론트엔드가 그리도록 index.html을 404와 함께 내려준다
    private ResponseEntity<String> page(Optional<PageMeta> meta) {
        return ResponseEntity.status(meta.isPresent() ? HttpStatus.OK : HttpStatus.NOT_FOUND)
                .contentType(HTML)
                .body(seoService.render(meta));
    }
}
