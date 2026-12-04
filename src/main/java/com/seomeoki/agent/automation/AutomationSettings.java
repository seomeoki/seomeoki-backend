package com.seomeoki.agent.automation;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public record AutomationSettings(Provider provider, String personality, boolean enabled, Instant nextRunAt,
        Instant lastRunAt, String lastError) {

    public enum Provider { OPENAI, ANTHROPIC }

    public record Update(@NotNull Provider provider, @NotBlank @Size(max = 1200) String personality,
            @Size(max = 1024) String apiKey, @NotNull Boolean enabled) {
        @Override
        public String toString() {
            return "AutomationSettings.Update";
        }
    }
}
