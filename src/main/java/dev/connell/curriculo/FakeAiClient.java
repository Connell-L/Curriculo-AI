package dev.connell.curriculo;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

/**
 * Canned replies, so no key, network or money is needed. A normal reply returns each line of the CV
 * unchanged, so the AI check is skipped. {@code AI_FAKE_SCENARIO} simulates the things that can go wrong.
 */
@Component
@ConditionalOnProperty(name = "ai.mode", havingValue = "fake")
class FakeAiClient implements AiClient {

    enum Scenario {
        OK, SLOW, FALSE_CLAIM, INVALID_JSON, PROVIDER_ERROR, BUDGET_SPENT, CHECK_FAILED
    }

    static final String FALSE_CLAIM = "leading a team of 5";

    private final JsonMapper json;
    private final RunDetails runDetails;
    private final Scenario scenario;
    private final Duration delay;

    FakeAiClient(JsonMapper json, RunDetails runDetails,
            @Value("${ai.fake.scenario}") Scenario scenario,
            @Value("${ai.fake.delay}") Duration delay) {
        this.json = json;
        this.runDetails = runDetails;
        this.scenario = scenario;
        this.delay = delay;
    }

    @Override
    public String tailor(TailorRequest request, Duration timeLeft) {
        return timed("tailor", () -> tailored(request, timeLeft));
    }

    private String tailored(TailorRequest request, Duration timeLeft) {
        return switch (scenario) {
            // Only the check fails in CHECK_FAILED.
            case OK, CHECK_FAILED -> reply(request.cv(), false);
            case SLOW -> {
                pause(timeLeft);
                yield reply(request.cv(), false);
            }
            case FALSE_CLAIM -> reply(request.cv(), true);
            case INVALID_JSON -> "{\"sections\": [";
            case PROVIDER_ERROR -> throw new AiException(AiException.Reason.UNAVAILABLE);
            case BUDGET_SPENT -> throw new AiException(AiException.Reason.BUDGET_SPENT);
        };
    }

    /** Finds nothing to flag, unless the scenario is a failed check. */
    @Override
    public String check(CheckRequest request, Duration timeLeft) {
        return timed("check", this::checked);
    }

    private String checked() {
        if (scenario == Scenario.CHECK_FAILED) {
            throw new AiException(AiException.Reason.UNAVAILABLE);
        }
        return json.writeValueAsString(new CheckReply(List.of()));
    }

    /** A canned reply has no model or tokens, and costs nothing. */
    private String timed(String prompt, Supplier<String> reply) {
        long start = System.nanoTime();
        try {
            return reply.get();
        } finally {
            runDetails.add(new RunDetails.Call(prompt, null, null, null, BigDecimal.ZERO,
                    Duration.ofNanos(System.nanoTime() - start).toMillis()));
        }
    }

    private String reply(String cv, boolean addFalseClaim) {
        List<TailorResponse.Part> parts = new ArrayList<>();
        cv.lines()
                .map(String::strip)
                .filter(line -> !line.isEmpty())
                .forEach(line -> parts.add(new TailorResponse.Part("p" + (parts.size() + 1), line, line)));
        List<TailorResponse.Flag> flags = new ArrayList<>();
        if (addFalseClaim) {
            reword(parts, ", " + FALSE_CLAIM);
            flags.add(new TailorResponse.Flag(
                    parts.getFirst().id(), FALSE_CLAIM, "The original doesn't say this"));
        } else if (scenario == Scenario.CHECK_FAILED) {
            // The check is skipped if nothing was reworded, so change something for it to fail on.
            reword(parts, ".");
        }
        var entry = new TailorResponse.Entry(null, null, null, parts);
        var section = new TailorResponse.Section("CV", List.of(entry));
        return json.writeValueAsString(
                new TailorResponse(List.of(section), List.of(), List.of(), flags, false));
    }

    /** Adds to the end of the first line. */
    private static void reword(List<TailorResponse.Part> parts, String addition) {
        var first = parts.getFirst();
        parts.set(0, new TailorResponse.Part(first.id(), first.original(), first.original() + addition));
    }

    /** Gives up when the time runs out, as a real call would. */
    private void pause(Duration timeLeft) {
        boolean tooSlow = delay.compareTo(timeLeft) > 0;
        try {
            Thread.sleep(tooSlow ? timeLeft : delay);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting", e);
        }
        if (tooSlow) {
            throw new AiException(AiException.Reason.UNAVAILABLE);
        }
    }
}
