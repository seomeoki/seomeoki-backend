package com.seomeoki.report.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class NewMemberLimitServiceTest {

    @Test
    void countsHttpLinks() {
        assertThat(NewMemberLimitService.countLinks("a https://x.com b HTTP://y.kr/p?q=1 ftp://z")).isEqualTo(2);
        assertThat(NewMemberLimitService.countLinks(null)).isZero();
    }
}
