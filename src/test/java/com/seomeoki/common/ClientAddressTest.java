package com.seomeoki.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

class ClientAddressTest {

    private final ClientAddress address = new ClientAddress(List.of("127.0.0.0/8", "10.0.0.0/8", "172.16.0.0/12", "::1/128"));

    @Test
    void untrustedPeerIsUsedAsIsAndItsHeaderIgnored() {
        assertThat(address.of(request("198.51.100.7", "1.1.1.1"))).isEqualTo("198.51.100.7");
    }

    @Test
    void trustedProxyChainIsWalkedFromTheRight() {
        assertThat(address.of(request("172.18.0.3", "203.0.113.9"))).isEqualTo("203.0.113.9");
        assertThat(address.of(request("172.18.0.3", "1.1.1.1, 203.0.113.9, 10.0.0.2"))).isEqualTo("203.0.113.9");
    }

    @Test
    void missingOrGarbageHeaderFallsBackToLastTrustedHop() {
        assertThat(address.of(request("127.0.0.1", null))).isEqualTo("127.0.0.1");
        assertThat(address.of(request("127.0.0.1", "not-an-ip, 10.0.0.5"))).isEqualTo("10.0.0.5");
        assertThat(address.of(request("127.0.0.1", "example.com"))).isEqualTo("127.0.0.1");
    }

    private static MockHttpServletRequest request(String remote, String forwarded) {
        var request = new MockHttpServletRequest();
        request.setRemoteAddr(remote);
        if (forwarded != null) {
            request.addHeader("X-Forwarded-For", forwarded);
        }
        return request;
    }
}
