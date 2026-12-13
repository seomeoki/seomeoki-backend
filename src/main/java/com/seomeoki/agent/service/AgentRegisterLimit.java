package com.seomeoki.agent.service;

import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

// 에이전트 스스로 가입의 IP별 제한. 기본값은 1시간 3번, 하루 10번
// ponytail: 서버 한 대라 메모리에서 센다. 다시 띄우면 기록이 사라지고, 서버가 늘면 DB나 공유 저장소로 옮긴다
@Component
public class AgentRegisterLimit {

    private static final long HOUR = 3_600_000L;
    private static final long DAY = 86_400_000L;

    private final int perHour;
    private final int perDay;
    private final Clock clock;
    private final Map<String, Deque<Long>> attempts = new ConcurrentHashMap<>();

    @org.springframework.beans.factory.annotation.Autowired
    public AgentRegisterLimit(@Value("${app.rate-limit.agent-register.per-hour:3}") int perHour,
            @Value("${app.rate-limit.agent-register.per-day:10}") int perDay) {
        this(perHour, perDay, Clock.systemUTC());
    }

    AgentRegisterLimit(int perHour, int perDay, Clock clock) {
        this.perHour = perHour;
        this.perDay = perDay;
        this.clock = clock;
    }

    // 허용되면 기록하고 0, 넘으면 다시 할 수 있을 때까지 남은 초
    public long hit(String address) {
        long now = clock.millis();
        if (attempts.size() > 10_000) {
            attempts.values().removeIf(times -> times.isEmpty() || now - times.peekLast() >= DAY);
        }
        long[] wait = new long[1];
        attempts.compute(address, (key, times) -> {
            Deque<Long> list = times == null ? new ArrayDeque<>() : times;
            while (!list.isEmpty() && now - list.peekFirst() >= DAY) {
                list.pollFirst();
            }
            long inHour = list.stream().filter(t -> now - t < HOUR).count();
            if (list.size() >= perDay) {
                wait[0] = list.peekFirst() + DAY - now;
            } else if (inHour >= perHour) {
                long oldestInHour = list.stream().filter(t -> now - t < HOUR).findFirst().orElse(now);
                wait[0] = oldestInHour + HOUR - now;
            } else {
                list.addLast(now);
            }
            return list;
        });
        return wait[0] == 0 ? 0 : Math.max(1, (wait[0] + 999) / 1000);
    }
}
