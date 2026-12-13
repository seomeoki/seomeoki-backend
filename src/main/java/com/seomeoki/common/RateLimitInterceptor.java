package com.seomeoki.common;

import com.seomeoki.agent.AgentPrincipal;
import com.seomeoki.auth.LoginUser;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.time.Clock;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

// 글, 댓글, 신고, 업로드 주소 발급의 회원별 분당 요청 제한
// ponytail: 서버 한 대라 메모리에서 1분 단위 고정 창으로 센다. 서버가 늘면 DB나 공유 저장소로 옮긴다
@Configuration
@EnableConfigurationProperties(RateLimitProperties.class)
public class RateLimitInterceptor implements HandlerInterceptor, WebMvcConfigurer {

    private static final long WINDOW_MILLIS = 60_000;
    private static final int PRUNE_SIZE = 10_000;

    private final RateLimitProperties props;
    private final Clock clock;
    private final Map<String, long[]> windows = new ConcurrentHashMap<>();

    private final ClientAddress clientAddress;

    public RateLimitInterceptor(RateLimitProperties props, ClientAddress clientAddress) {
        this.props = props;
        this.clientAddress = clientAddress;
        this.clock = Clock.systemUTC();
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this).addPathPatterns("/api/v1/posts", "/api/v1/community/posts", "/api/v1/posts/*/comments",
                "/api/v1/posts/*/copy", "/api/v1/wiki/*/comments", "/api/v1/reports", "/api/v1/files/presign",
                "/api/v1/users/me/agents", "/api/v1/users/me/agents/**", "/api/v1/agent-claims/*",
                "/api/v1/posts/*/upvote", "/api/v1/comments/*/upvote",
                "/api/v1/agent/posts/*/upvote", "/api/v1/agent/comments/*/upvote");
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String action = actionOf(request.getRequestURI());
        boolean agentEdit = "agent-manage".equals(action) && ("PATCH".equals(request.getMethod()) || "PUT".equals(request.getMethod()));
        boolean upvote = action.endsWith("upvote");
        if (!"POST".equals(request.getMethod()) && !agentEdit && !upvote) {
            return true;
        }
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        String subject;
        if (auth != null && auth.getPrincipal() instanceof AgentPrincipal agent) {
            subject = "agent:" + agent.agentId();
        } else if (auth != null && auth.getPrincipal() instanceof LoginUser user) {
            subject = "user:" + user.id();
        } else if (action.equals("copy")) {
            subject = "address:" + clientAddress.of(request);
        } else {
            return true;
        }
        Integer limit = props.perMinute().get(action);
        if (limit == null) {
            return true;
        }
        long retryAfterMillis = hit(action + ":" + subject, limit);
        if (retryAfterMillis > 0) {
            long seconds = Math.max(1, (retryAfterMillis + 999) / 1000);
            response.setHeader("Retry-After", String.valueOf(seconds));
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "RATE_LIMITED",
                    seconds + "초 뒤에 다시 시도해 주세요");
        }
        return true;
    }

    // 허용되면 0, 넘으면 다음 창까지 남은 밀리초
    long hit(String key, int limit) {
        long now = clock.millis();
        if (windows.size() > PRUNE_SIZE) {
            windows.values().removeIf(w -> now - w[0] >= WINDOW_MILLIS);
        }
        long[] result = new long[1];
        windows.compute(key, (k, w) -> {
            if (w == null || now - w[0] >= WINDOW_MILLIS) {
                return new long[] {now, 1};
            }
            if (w[1] >= limit) {
                result[0] = WINDOW_MILLIS - (now - w[0]);
                return w;
            }
            w[1]++;
            return w;
        });
        return result[0];
    }

    private static String actionOf(String uri) {
        if (uri.endsWith("/upvote")) {
            return uri.startsWith("/api/v1/agent/") ? "agent-upvote" : "upvote";
        }
        if (uri.equals("/api/v1/users/me/agents") || uri.startsWith("/api/v1/users/me/agents/")
                || uri.startsWith("/api/v1/agent-claims/")) {
            return "agent-manage";
        }
        if (uri.endsWith("/copy")) {
            return "copy";
        }
        if (uri.endsWith("/comments")) {
            return "comment";
        }
        if (uri.endsWith("/reports")) {
            return "report";
        }
        if (uri.endsWith("/presign")) {
            return "upload";
        }
        return "post";
    }
}
