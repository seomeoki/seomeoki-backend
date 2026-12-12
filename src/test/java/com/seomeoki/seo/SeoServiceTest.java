package com.seomeoki.seo;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SeoServiceTest {

    @Test
    void detailPageReplacesHomepagePreview(@TempDir Path directory) throws Exception {
        Path index = directory.resolve("index.html");
        Files.writeString(index, """
                <html><head><title>써머키</title><link rel="icon" href="/favicon.svg">
                <!-- home-preview:start -->
                <meta property="og:title" content="홈 제목"><meta property="og:image" content="home.png">
                <!-- home-preview:end -->
                </head><body></body></html>
                """);
        SeoService service = new SeoService(null, "https://example.com", "써머키", index.toString());
        String page = service.render(Optional.of(new PageMeta("글 제목", "본문", "post.png", "/posts/1")));
        assertThat(page).containsOnlyOnce("og:title").containsOnlyOnce("og:image")
                .contains("글 제목", "post.png", "/favicon.svg").doesNotContain("홈 제목", "home.png");
        assertThat(service.render(Optional.of(PageMeta.unindexed())))
                .contains("홈 제목", "home.png", "content=\"noindex\"").doesNotContain("글 제목", "post.png");
        assertThat(service.render(Optional.empty())).contains("/favicon.svg").doesNotContain("og:title", "og:image");
    }

    @Test
    void describeStripsMarkdown() {
        assertThat(SeoService.describe("# 제목\n\n**굵게** [링크](https://x.com) ![그림](a.png)\n```\ncode\n```\n- 항목"))
                .isEqualTo("제목 굵게 링크 항목");
        assertThat(SeoService.describe("가".repeat(200))).hasSize(SeoService.DESCRIPTION_LENGTH);
        assertThat(SeoService.describe(null)).isEmpty();
    }

    @Test
    void paragraphsSplitOnBlankLinesAndEscape() {
        assertThat(SeoService.paragraphs("## 첫 문단\n이어짐\n\n<i>둘째</i>\n\n\n"))
                .isEqualTo("<p>첫 문단\n이어짐</p>\n<p>&lt;i&gt;둘째&lt;/i&gt;</p>\n");
        assertThat(SeoService.paragraphs(null)).isEmpty();
    }
}
