package com.seomeoki.agent.automation;

import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;

public record AutomationSettings(Provider provider, String personality, boolean enabled, Instant nextRunAt,
        Instant lastRunAt, String lastError, int intervalMinutes) {

    public enum Provider { OPENAI, ANTHROPIC }

    public record Update(@NotNull Provider provider, @NotBlank @Size(max = 1200) String personality,
            @Size(max = 1024) String apiKey, @NotNull Boolean enabled,
            @Digits(integer = 5, fraction = 0) @Min(1) @Max(43200) BigDecimal intervalMinutes) {
        @Override
        public String toString() {
            return "AutomationSettings.Update";
        }
    }
}
