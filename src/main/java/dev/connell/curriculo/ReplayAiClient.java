package dev.connell.curriculo;

import java.math.BigDecimal;
import java.time.Duration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Returns replies saved by record mode. It never uses the network, so it needs no key and costs nothing. */
@Component
@ConditionalOnProperty(name = "ai.mode", havingValue = "replay")
class ReplayAiClient implements AiClient {

    private final Recordings recordings;
    private final RunDetails runDetails;
    private final String model;
    private final String checkModel;

    ReplayAiClient(Recordings recordings, RunDetails runDetails, @Value("${ai.model}") String model,
            @Value("${ai.check-model}") String checkModel) {
        this.recordings = recordings;
        this.runDetails = runDetails;
        this.model = model;
        this.checkModel = checkModel;
    }

    @Override
    public String tailor(TailorRequest request, Duration timeLeft) {
        return saved(model, OpenRouterAiClient.PROMPT_VERSION, request);
    }

    @Override
    public String check(CheckRequest request, Duration timeLeft) {
        return saved(checkModel, OpenRouterAiClient.CHECK_PROMPT_VERSION, request);
    }

    private String saved(String model, String promptVersion, Object request) {
        long start = System.nanoTime();
        var reply = recordings.find(model, promptVersion, request);
        runDetails.add(new RunDetails.Call(promptVersion, model, null, null, BigDecimal.ZERO,
                Duration.ofNanos(System.nanoTime() - start).toMillis()));
        return reply.orElseThrow(() -> new AiException(AiException.Reason.NOT_RECORDED));
    }
}
