package com.seomeoki.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class CopyRateLimitTest {
    @Test
    void limitsAnonymousCopiesAndReturnsRetryTime() {
        var limiter = new RateLimitInterceptor(new RateLimitProperties(Map.of("copy", 1), null), new ClientAddress(java.util.List.of()));
        var request = new MockHttpServletRequest("POST", "/api/v1/posts/42/copy");
        var response = new MockHttpServletResponse();
        assertThat(limiter.preHandle(request, response, this)).isTrue();
        assertThatThrownBy(() -> limiter.preHandle(request, response, this)).isInstanceOf(ApiException.class);
        assertThat(response.getHeader("Retry-After")).isNotBlank();
    }
}
