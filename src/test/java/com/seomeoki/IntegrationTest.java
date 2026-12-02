package com.seomeoki;

import com.seomeoki.user.entity.User;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

// 통합 테스트 기반. 상속하면 PostgreSQL 컨테이너와 MockMvc를 쓸 수 있다
// 테스트는 짧은 시간에 많이 쓰므로 요청 제한을 넉넉하게 둔다
@SpringBootTest(properties = {"app.rate-limit.per-minute.post=10000", "app.rate-limit.per-minute.comment=10000",
        "app.rate-limit.per-minute.report=10000", "app.rate-limit.per-minute.upload=10000"})
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
public abstract class IntegrationTest {

    private static final AtomicInteger MEMBER_NUMBER = new AtomicInteger();

    protected static User onboardedMember() {
        User user = User.newMember();
        user.onboard("검증회원" + MEMBER_NUMBER.incrementAndGet(), List.of(), List.of());
        return user;
    }
}
