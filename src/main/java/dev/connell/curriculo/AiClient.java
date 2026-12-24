package dev.connell.curriculo;

/** Every AI call goes through here. The {@code AI_MODE} setting picks the implementation. */
public interface AiClient {

    /**
     * Returns the model's reply, which should be a {@link TailorResponse} as JSON.
     *
     * @throws AiException if there is no reply to return
     */
    String tailor(TailorRequest request);

    /**
     * The second call: returns the model's reply to the claim check, which should be a {@link CheckReply}
     * as JSON.
     *
     * @throws AiException as {@link #tailor} does
     */
    String check(CheckRequest request);
}
