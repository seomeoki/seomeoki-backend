package com.seomeoki.search.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SearchServiceTest {

    @Test
    void likeWildcardsAreEscaped() {
        assertThat(SearchService.likePattern("100%_a\\b")).isEqualTo("%100\\%\\_a\\\\b%");
    }
}
