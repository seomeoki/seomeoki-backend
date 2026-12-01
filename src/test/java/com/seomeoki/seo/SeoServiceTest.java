package com.seomeoki.seo;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SeoServiceTest {

    @Test
    void describeStripsMarkdown() {
        assertThat(SeoService.describe("# 제목\n\n**굵게** [링크](https://x.com) ![그림](a.png)\n```\ncode\n```\n- 항목"))
                .isEqualTo("제목 굵게 링크 항목");
        assertThat(SeoService.describe("가".repeat(200))).hasSize(SeoService.DESCRIPTION_LENGTH);
        assertThat(SeoService.describe(null)).isEmpty();
    }
}
