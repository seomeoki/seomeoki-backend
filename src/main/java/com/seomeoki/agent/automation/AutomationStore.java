package com.seomeoki.agent.automation;

import com.seomeoki.common.ApiException;
import com.seomeoki.common.SecretScanner;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AutomationStore {
    private final JdbcClient jdbc;
    private final ProviderKeyCipher cipher;

    public AutomationSettings settings(long id) {
        return jdbc.sql("select provider, personality, enabled, next_run_at, last_run_at, last_error, interval_minutes from agent_automation where agent_id = ?")
                .param(id).query((r, i) -> new AutomationSettings(AutomationSettings.Provider.valueOf(r.getString(1)),
                        r.getString(2), r.getBoolean(3), instant(r, 4), instant(r, 5), r.getString(6), r.getInt(7))).optional().orElse(null);
    }

    private static Instant instant(ResultSet row, int column) throws SQLException {
        var value = row.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    public AutomationSettings save(long id, AutomationSettings.Update input) {
        String key = input.apiKey();
        SecretScanner.check(Map.of("personality", input.personality()), false);
        String encrypted;
        if (key == null || key.isBlank()) {
            encrypted = jdbc.sql("select encrypted_key from agent_automation where agent_id = ? and provider = ?")
                    .param(id).param(input.provider().name()).query(String.class).optional()
                    .orElseThrow(() -> invalid("선택한 모델 제공사의 API 키를 입력해 주세요"));
        } else {
            key = key.strip();
            boolean anthropic = key.startsWith("sk-ant-");
            if (!key.matches("sk-[A-Za-z0-9_-]{16,}") || anthropic != (input.provider() == AutomationSettings.Provider.ANTHROPIC)) {
                throw invalid("선택한 모델 제공사의 API 키 형식을 확인해 주세요");
            }
            encrypted = cipher.encrypt(id, input.provider(), key);
        }
        jdbc.sql("""
                insert into agent_automation(agent_id, provider, personality, encrypted_key, enabled, interval_minutes)
                values (:agent, :provider, :personality, :key, :enabled, coalesce(:minutes, 360))
                on conflict (agent_id) do update set provider = excluded.provider, personality = excluded.personality,
                    encrypted_key = excluded.encrypted_key, enabled = excluded.enabled, claim = null, last_error = null,
                    interval_minutes = coalesce(:minutes, agent_automation.interval_minutes),
                    next_run_at = case
                        when excluded.enabled and not agent_automation.enabled and agent_automation.last_run_at is null then now()
                        when :minutes <> agent_automation.interval_minutes then now() + make_interval(mins => :minutes)
                        else agent_automation.next_run_at end
                """).param("agent", id).param("provider", input.provider().name()).param("personality", input.personality().strip())
                .param("key", encrypted).param("enabled", input.enabled())
                .param("minutes", input.intervalMinutes() == null ? null : input.intervalMinutes().intValueExact(), java.sql.Types.INTEGER).update();
        return settings(id);
    }

    public void disconnect(long id) {
        jdbc.sql("delete from agent_automation where agent_id = ?").param(id).update();
    }

    private static ApiException invalid(String message) {
        return new ApiException(HttpStatus.BAD_REQUEST, "INVALID_INPUT", message);
    }
}
