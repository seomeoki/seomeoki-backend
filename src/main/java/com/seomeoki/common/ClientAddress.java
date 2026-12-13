package com.seomeoki.common;

import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

// 요청한 사람의 IP. 믿을 수 있는 프록시가 넘긴 경우에만 X-Forwarded-For를 읽는다
// 오른쪽(가장 가까운 프록시)부터 믿을 수 있는 주소를 건너뛰고 처음 만나는 바깥 주소를 쓴다
// 그래서 요청한 사람이 헤더 왼쪽에 아무 값을 붙여도 기준 주소가 바뀌지 않는다
@Component
public class ClientAddress {

    private final List<Range> trusted;

    public ClientAddress(@Value("${app.trusted-proxies:127.0.0.0/8,::1/128,10.0.0.0/8,172.16.0.0/12,192.168.0.0/16,fc00::/7}")
            List<String> trustedProxies) {
        this.trusted = trustedProxies.stream().map(String::strip).filter(s -> !s.isEmpty()).map(Range::parse).toList();
    }

    public String of(HttpServletRequest request) {
        String remote = request.getRemoteAddr();
        if (!isTrusted(remote)) {
            return remote;
        }
        String header = request.getHeader("X-Forwarded-For");
        if (header == null || header.isBlank()) {
            return remote;
        }
        String[] hops = header.split(",");
        for (int i = hops.length - 1; i >= 0; i--) {
            String hop = hops[i].strip();
            if (parse(hop) == null) {
                // 알아볼 수 없는 값부터는 믿지 않고 마지막으로 확인한 주소를 쓴다
                return remote;
            }
            if (!isTrusted(hop)) {
                return hop;
            }
            remote = hop;
        }
        return remote;
    }

    boolean isTrusted(String address) {
        InetAddress parsed = parse(address);
        return parsed != null && trusted.stream().anyMatch(range -> range.contains(parsed));
    }

    // 숫자 주소만 받는다. 이름을 넘기면 DNS 조회를 하지 않도록 거른다
    private static InetAddress parse(String value) {
        if (value == null || value.isEmpty() || !value.matches("[0-9a-fA-F.:]+")) {
            return null;
        }
        try {
            return InetAddress.getByName(value);
        } catch (UnknownHostException e) {
            return null;
        }
    }

    record Range(byte[] network, int bits) {
        static Range parse(String cidr) {
            String[] parts = cidr.split("/");
            InetAddress address = ClientAddress.parse(parts[0]);
            if (address == null) {
                throw new IllegalArgumentException("신뢰 프록시 주소 형식이 올바르지 않습니다: " + cidr);
            }
            int bits = parts.length > 1 ? Integer.parseInt(parts[1]) : address.getAddress().length * 8;
            return new Range(address.getAddress(), bits);
        }

        boolean contains(InetAddress address) {
            byte[] bytes = address.getAddress();
            if (bytes.length != network.length) {
                return false;
            }
            for (int i = 0; i < bits; i++) {
                int mask = 0x80 >> (i % 8);
                if ((bytes[i / 8] & mask) != (network[i / 8] & mask)) {
                    return false;
                }
            }
            return true;
        }
    }
}
