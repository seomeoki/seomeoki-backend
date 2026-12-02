package com.seomeoki.auth;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.redirectedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.seomeoki.IntegrationTest;
import com.seomeoki.auth.repository.SocialAccountRepository;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import jakarta.servlet.http.Cookie;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.util.UriComponentsBuilder;

class NaverLoginIntegrationTest extends IntegrationTest {

    private static final String USER_ID = UUID.randomUUID().toString();
    private static HttpServer provider;
    private static volatile String profile;
    private static volatile String tokenRequest;

    @Autowired
    MockMvc mvc;

    @Autowired
    SocialAccountRepository socialAccounts;

    @DynamicPropertySource
    static void providerEndpoints(DynamicPropertyRegistry properties) throws IOException {
        provider = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        provider.createContext("/token", exchange -> {
            tokenRequest = URLDecoder.decode(new String(exchange.getRequestBody().readAllBytes(), UTF_8), UTF_8);
            sendJson(exchange, """
                    {"access_token":"test-token","token_type":"bearer","expires_in":"3600"}
                    """);
        });
        provider.createContext("/me", exchange -> sendJson(exchange, profile));
        provider.start();
        String origin = "http://127.0.0.1:" + provider.getAddress().getPort();
        String prefix = "spring.security.oauth2.client.provider.naver.";
        properties.add(prefix + "token-uri", () -> origin + "/token");
        properties.add(prefix + "user-info-uri", () -> origin + "/me");
        properties.add("spring.security.oauth2.client.registration.naver.client-id", () -> "test-id");
        properties.add("spring.security.oauth2.client.registration.naver.client-secret", () -> "test-secret");
    }

    @AfterAll
    static void stopProvider() {
        provider.stop(0);
    }

    @Test
    void callbackSignsInWithNestedIdAndReusesAccount() throws Exception {
        profile = """
                {"resultcode":"00","response":{"id":"%s","nickname":"first"}}
                """.formatted(USER_ID);
        Cookie session = login("/");
        Long id = socialAccounts.findByProviderAndProviderUserId("naver", USER_ID).orElseThrow().getUser().getId();
        mvc.perform(get("/api/v1/auth/me").cookie(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id));

        profile = """
                {"resultcode":"00","response":{"id":"%s","nickname":"changed"}}
                """.formatted(USER_ID);
        mvc.perform(get("/api/v1/auth/me").cookie(login("/")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(id));
    }

    @Test
    void callbackRejectsProfileWithoutNestedId() throws Exception {
        profile = """
                {"resultcode":"00","id":"unrelated","response":{}}
                """;
        var accountCount = socialAccounts.count();
        login("/?loginError=true");
        assertThat(socialAccounts.count()).isEqualTo(accountCount);
    }

    @Test
    void cancelledConsentReturnsWithoutCreatingAnAccountOrSessionLogin() throws Exception {
        long before = socialAccounts.count();
        var attempt = startLogin();
        tokenRequest = null;
        mvc.perform(get("/api/v1/auth/oauth2/code/naver").param("error", "access_denied")
                        .param("state", attempt.state()).cookie(attempt.session()))
                .andExpect(redirectedUrl("/?loginError=true"));
        assertThat(tokenRequest).isNull();
        assertThat(socialAccounts.count()).isEqualTo(before);
        mvc.perform(get("/api/v1/auth/me").cookie(attempt.session())).andExpect(status().isUnauthorized());
    }

    private record LoginAttempt(String state, Cookie session) {}

    private LoginAttempt startLogin() throws Exception {
        var initial = mvc.perform(get("/oauth2/authorization/naver"))
                .andExpect(status().is3xxRedirection()).andReturn().getResponse();
        String location = initial.getRedirectedUrl();
        assertThat(location).startsWith("https://nid.naver.com/oauth2.0/authorize?")
                .contains("redirect_uri=http://localhost/api/v1/auth/oauth2/code/naver");
        String state = UriComponentsBuilder.fromUriString(location).build().getQueryParams().getFirst("state");
        return new LoginAttempt(URLDecoder.decode(state, UTF_8), initial.getCookie("SESSION"));
    }

    private Cookie login(String expectedRedirect) throws Exception {
        var attempt = startLogin();
        var callback = mvc.perform(get("/api/v1/auth/oauth2/code/naver").param("code", "test-code")
                        .param("state", attempt.state()).cookie(attempt.session()))
                .andExpect(redirectedUrl(expectedRedirect)).andReturn().getResponse();
        assertThat(tokenRequest.split("&")).contains("state=" + attempt.state(), "client_secret=test-secret");
        Cookie rotated = callback.getCookie("SESSION");
        return rotated == null ? attempt.session() : rotated;
    }

    private static void sendJson(HttpExchange exchange, String json) throws IOException {
        try (exchange) {
            byte[] body = json.getBytes(UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
        }
    }
}
