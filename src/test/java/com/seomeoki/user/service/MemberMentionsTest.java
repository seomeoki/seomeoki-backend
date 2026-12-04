package com.seomeoki.user.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class MemberMentionsTest {

    @Test
    void extractsMentionsOnce() {
        assertThat(MemberMentions.extract("@민지 안녕 @dev_kim, 다시 @민지 그리고 mail@test.com @a @@별명 @abcdefghijklmnopqrstu"))
                .containsExactly("민지", "dev_kim");
    }

    @Test
    void nullBodyHasNoMentions() {
        assertThat(MemberMentions.extract(null)).isEmpty();
    }
}
