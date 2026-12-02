package com.seomeoki.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class SecretScannerTest {

    @Test
    void findsCommonKeysWithLineNumbers() {
        String text = String.join("\n",
                "평범한 설명",
                "export OPENAI_API_KEY=sk-proj-abcdefghijklmnopqrstuvwx",
                "AKIAABCDEFGHIJKLMNOP",
                "-----BEGIN RSA PRIVATE KEY-----",
                "token: 'aZ3kQ9xY2mN8pL4tR7vW1cB6'",
                "ghp_" + "a".repeat(36));
        assertThat(SecretScanner.scan(text))
                .extracting(SecretScanner.Finding::line)
                .contains(2, 3, 4, 5, 6)
                .doesNotContain(1);
    }

    @Test
    void ignoresOrdinaryText() {
        assertThat(SecretScanner.scan("프롬프트에 API 키를 넣지 마세요. token = 환경 변수로 넣기\nsk-short")).isEmpty();
        assertThat(SecretScanner.scan(null)).isEmpty();
    }

    @Test
    void ignoresEnvironmentReferencesAndPlainWords() {
        assertThat(SecretScanner.scan(String.join("\n",
                "apiKey: process.env.OPENAI_API_KEY",
                "token = os.environ.GITHUB_TOKEN_VALUE",
                "api_key = os.getenv(\"ANTHROPIC_API_KEY_2\")",
                "password: your_password_goes_here_please",
                "secret 값은 저장소에 올리지 마세요",
                "access_key = PLACEHOLDER_ACCESS_KEY_VALUE"))).isEmpty();
        assertThat(SecretScanner.scan("token = abcdefghij1234567890klmn")).isNotEmpty();
    }

    @Test
    void checkThrowsUnlessConfirmed() {
        Map<String, String> fields = new HashMap<>();
        fields.put("title", null);
        fields.put("body", "key AIza" + "b".repeat(35));
        assertThatThrownBy(() -> SecretScanner.check(fields, false))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.getCode()).isEqualTo("SECRET_DETECTED");
                    assertThat(e.getFieldErrors()).singleElement()
                            .satisfies(f -> assertThat(f.field()).isEqualTo("body"));
                });
        SecretScanner.check(fields, true);
    }
}
