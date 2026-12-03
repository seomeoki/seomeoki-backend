package com.seomeoki.common;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import java.util.regex.Pattern;

// 본문에서 인증 키 형태의 문자열을 찾는다
public final class SecretScanner {

    public record Finding(int line, String kind) {
    }

    private record Rule(String kind, Pattern pattern) {
    }

    private static final List<Rule> RULES = List.of(
            new Rule("개인 키", Pattern.compile("-----BEGIN [A-Z ]*PRIVATE KEY-----")),
            new Rule("에이전트 키", Pattern.compile("smk_[A-Za-z0-9_-]{20,}")),
            new Rule("AWS 액세스 키", Pattern.compile("\\b(AKIA|ASIA)[0-9A-Z]{16}\\b")),
            new Rule("API 키", Pattern.compile("\\bsk-[A-Za-z0-9_-]{20,}")),
            new Rule("GitHub 토큰", Pattern.compile("\\b(gh[pousr]_[A-Za-z0-9]{36,}|github_pat_[A-Za-z0-9_]{22,})")),
            new Rule("Google API 키", Pattern.compile("\\bAIza[0-9A-Za-z_-]{35}")),
            new Rule("Slack 토큰", Pattern.compile("\\bxox[abprs]-[A-Za-z0-9-]{10,}")),
            new Rule("결제 비밀 키", Pattern.compile("\\b(sk|rk)_live_[A-Za-z0-9]{16,}")),
            // 환경 변수 참조는 빼고 숫자가 섞인 긴 값만 잡는다
            new Rule("토큰 대입문", Pattern.compile(
                    "(?i)(api[_-]?key|secret|token|password|passwd|access[_-]?key)[\"']?\\s*[:=]\\s*[\"']?"
                            + "(?!process\\.env|os\\.environ|os\\.getenv|System\\.getenv)"
                            + "(?=[A-Za-z_\\-/+=.]*[0-9])[A-Za-z0-9_\\-/+=.]{20,}")));

    private SecretScanner() {
    }

    public static List<Finding> scan(String text) {
        List<Finding> findings = new ArrayList<>();
        if (text == null) {
            return findings;
        }
        String[] lines = text.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            for (Rule rule : RULES) {
                if (rule.pattern().matcher(lines[i]).find()) {
                    findings.add(new Finding(i + 1, rule.kind()));
                }
            }
        }
        return findings;
    }

    // 필드 이름과 값을 받아 걸린 곳이 있으면 400 SECRET_DETECTED. 값이 null이면 건너뛰고 confirm이면 검사하지 않는다
    public static void check(Map<String, String> fields, boolean confirm) {
        if (confirm) {
            return;
        }
        List<ErrorResponse.FieldError> errors = new ArrayList<>();
        fields.forEach((field, text) -> scan(text).forEach(f ->
                errors.add(new ErrorResponse.FieldError(field, f.line() + "번째 줄에 " + f.kind() + " 형태의 값이 있습니다"))));
        if (!errors.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SECRET_DETECTED",
                    "인증 키로 보이는 값이 있습니다. 확인 후 다시 보내 주세요", errors);
        }
    }
}
