package dev.connell.curriculo;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

/**
 * For development: what each AI call in a run used, retries included. It is sent in a response header, so
 * that failed runs have it too. Off unless {@code AI_RUN_DETAILS} is set. Even then, a page on another
 * origin, such as the public site, can't read the header, because {@link CorsConfig} doesn't expose it.
 */
@Component
class RunDetails {

    static final String HEADER = "X-Run-Details";

    /** One AI call. A null is something the provider didn't say, or that the mode doesn't have. */
    record Call(String prompt, String model, Long inputTokens, Long outputTokens, BigDecimal costUsd, long timeMs) {}

    private record Run(String mode, List<Call> calls) {}

    private final JsonMapper json;
    private final boolean enabled;
    private final String mode;
    // A run's calls are all made on its request's thread.
    private final ThreadLocal<List<Call>> calls = new ThreadLocal<>();

    RunDetails(JsonMapper json, @Value("${ai.run-details}") boolean enabled, @Value("${ai.mode}") String mode) {
        this.json = json;
        this.enabled = enabled;
        this.mode = mode.toLowerCase(Locale.ROOT);
    }

    void start() {
        if (enabled) {
            calls.set(new ArrayList<>());
        }
    }

    void add(Call call) {
        var run = calls.get();
        if (run != null) {
            run.add(call);
        }
    }

    /** Ends the run and returns the header's value, or nothing if run details are off. */
    Optional<String> finish() {
        var run = calls.get();
        calls.remove();
        return Optional.ofNullable(run).map(made -> json.writeValueAsString(new Run(mode, made)));
    }
}
