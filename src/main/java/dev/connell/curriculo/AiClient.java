package dev.connell.curriculo;

import org.springframework.web.server.ResponseStatusException;

/** Every AI call goes through here. The {@code AI_MODE} setting picks the implementation. */
public interface AiClient {

    /**
     * Returns the model's reply, which should be a {@link TailorResponse} as JSON.
     *
     * @throws ResponseStatusException with status 502 if the provider fails, or 503 if the budget is spent
     */
    String tailor(TailorRequest request);

    /**
     * The second call: returns the model's reply to the claim check, which should be a {@link CheckReply}
     * as JSON.
     *
     * @throws ResponseStatusException as {@link #tailor} does
     */
    String check(CheckRequest request);
}
