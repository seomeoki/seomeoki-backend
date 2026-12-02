package com.seomeoki.notification.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class NotificationServiceTest {

    @Test
    void extractsMentionsOnce() {
        assertThat(NotificationService.extractMentions("@민지 안녕 @dev_kim, 다시 @민지 그리고 mail@test.com @a"))
                .containsExactly("민지", "dev_kim");
    }

    @Test
    void nullBodyHasNoMentions() {
        assertThat(NotificationService.extractMentions(null)).isEmpty();
    }
}
