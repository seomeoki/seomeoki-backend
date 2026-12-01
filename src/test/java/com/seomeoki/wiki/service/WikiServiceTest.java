package com.seomeoki.wiki.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class WikiServiceTest {

    @Test
    void slugFromTitle() {
        assertThat(WikiService.slugOf("  Claude  Code ")).isEqualTo("claude-code");
        assertThat(WikiService.slugOf("프롬프트 캐싱")).isEqualTo("프롬프트-캐싱");
    }
}
