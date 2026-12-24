package dev.connell.curriculo;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

/** Returns replies saved by record mode. It never uses the network, so it needs no key and costs nothing. */
@Component
@ConditionalOnProperty(name = "ai.mode", havingValue = "replay")
class ReplayAiClient implements AiClient {

    private final Recordings recordings;
    private final String model;

    ReplayAiClient(Recordings recordings, @Value("${ai.model}") String model) {
        this.recordings = recordings;
        this.model = model;
    }

    @Override
    public String tailor(TailorRequest request) {
        // Not a 502, which would be retried.
        return recordings.find(model, OpenRouterAiClient.PROMPT_VERSION, request)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                        "No saved response for this CV, advert, model and prompt. "
                                + "Send the same request with AI_MODE=record first."));
    }
}
