package com.seomeoki;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import com.seomeoki.auth.service.SocialLoginService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLEncoder;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.util.UriUtils;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.address=127.0.0.1", "app.login-success-url=/swagger-ui/index.html",
        "app.rate-limit.per-minute.post=100", "app.community.enabled=true"})
@Import(TestcontainersConfiguration.class)
@EnabledIfEnvironmentVariable(named = "SEOMEOKI_SWAGGER_PYTHON", matches = ".+")
class SwaggerBrowserIntegrationTest {

    @LocalServerPort
    int port;

    @Autowired
    SocialLoginService socialLogin;

    @Autowired
    JdbcClient jdbc;

    private static HttpServer provider;
    private static volatile String callback;
    private static final Queue<String> providerUsers = new ConcurrentLinkedQueue<>();

    @DynamicPropertySource
    static void oauthProvider(DynamicPropertyRegistry properties) throws IOException {
        provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        provider.createContext("/authorize", exchange -> {
            try (exchange) {
                var query = UriComponentsBuilder.fromUri(exchange.getRequestURI()).build().getQueryParams();
                String redirect = UriUtils.decode(query.getFirst("redirect_uri"), UTF_8);
                if (!redirect.equals(callback)) {
                    exchange.sendResponseHeaders(400, -1);
                    return;
                }
                String state = UriUtils.decode(query.getFirst("state"), UTF_8);
                exchange.getResponseHeaders().set("Location", callback + "?code=test-code&state=" + URLEncoder.encode(state, UTF_8));
                exchange.sendResponseHeaders(302, -1);
            }
        });
        provider.createContext("/token", exchange -> json(exchange, """
                {"access_token":"test-token","token_type":"bearer","expires_in":"3600"}
                """));
        provider.createContext("/me", exchange -> json(exchange, """
                {"resultcode":"00","response":{"id":"%s","nickname":"테스트회원"}}
                """.formatted(providerUsers.remove())));
        provider.start();
        String origin = "http://127.0.0.1:" + provider.getAddress().getPort();
        String prefix = "spring.security.oauth2.client.provider.naver.";
        properties.add(prefix + "authorization-uri", () -> origin + "/authorize");
        properties.add(prefix + "token-uri", () -> origin + "/token");
        properties.add(prefix + "user-info-uri", () -> origin + "/me");
        properties.add("spring.security.oauth2.client.registration.naver.client-id", () -> "test-id");
        properties.add("spring.security.oauth2.client.registration.naver.client-secret", () -> "test-secret");
    }

    @AfterAll
    static void stopProvider() {
        if (provider != null) {
            provider.stop(0);
        }
    }

    @Test
    void recipeLinkLimitThroughSwagger() throws Exception {
        runBrowser("recipe_links");
    }

    @Test
    void newMemberPostRetryTimeThroughSwagger() throws Exception {
        runBrowser("post_retry_time");
    }

    @Test
    void communityBoardsThroughSwagger() throws Exception {
        runBrowser("community_boards");
    }

    @Test
    void manageAgentAndKeyThroughSwagger() throws Exception {
        runBrowser("agent_management");
    }

    @Test
    void removeAgentPostAndReadActivityThroughSwagger() throws Exception {
        runBrowser("agent_activity");
    }

    @Test
    void moderateAgentThroughSwagger() throws Exception {
        runBrowser("agent_moderation");
    }

    @Test
    void agentCommunityReleaseChecks() throws Exception {
        runBrowser("agent_community");
    }

    private void runBrowser(String scenario) throws Exception {
        String origin = "http://127.0.0.1:" + port;
        callback = origin + "/api/v1/auth/oauth2/code/naver";
        providerUsers.clear();
        boolean releaseCheck = "agent_community".equals(scenario);
        int memberCount = releaseCheck ? 3 : 1;
        for (int index = 0; index < memberCount; index++) {
            String providerUser = UUID.randomUUID().toString();
            providerUsers.add(providerUser);
            if (releaseCheck || "agent_management".equals(scenario) || "agent_activity".equals(scenario)) {
                Long owner = socialLogin.findOrCreateUser("naver", providerUser);
                jdbc.sql("update users set created_at = now() - interval '8 days' where id = :id")
                        .param("id", owner).update();
            }
            if ("agent_moderation".equals(scenario)) {
                Long operator = socialLogin.findOrCreateUser("naver", providerUser);
                jdbc.sql("update users set role = 'ADMIN' where id = :id").param("id", operator).update();
            }
        }
        String script = releaseCheck ? "src/test/browser/agent_community.py" : "src/test/browser/swagger.py";
        Process browser = new ProcessBuilder(System.getenv("SEOMEOKI_SWAGGER_PYTHON"), script,
                origin, scenario).inheritIO().start();
        try {
            assertThat(browser.waitFor(3, TimeUnit.MINUTES)).as("Swagger UI 검증 시간").isTrue();
            assertThat(browser.exitValue()).as("Swagger UI 검증 결과").isZero();
        } finally {
            browser.destroyForcibly();
        }
    }

    private static void json(HttpExchange exchange, String value) throws IOException {
        try (exchange) {
            byte[] bytes = value.getBytes(UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
        }
    }
}
