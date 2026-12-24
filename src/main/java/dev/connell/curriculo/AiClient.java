package dev.connell.curriculo;

import java.time.Duration;

/** Every AI call goes through here. The {@code AI_MODE} setting picks the implementation. */
public interface AiClient {

    /**
     * Returns the model's reply, which should be a {@link TailorResponse} as JSON.
     *
     * @param timeLeft what is left of the request's time limit, so the longest this call may take
     * @throws AiException if there is no reply to return
     */
    String tailor(TailorRequest request, Duration timeLeft);

    /**
     * The second call: returns the model's reply to the claim check, which should be a {@link CheckReply}
     * as JSON.
     *
     * @throws AiException as {@link #tailor} does
     */
    String check(CheckRequest request, Duration timeLeft);
}
