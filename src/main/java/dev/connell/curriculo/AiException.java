package dev.connell.curriculo;

/**
 * A failed AI call, or a reply that can't be used. The message is fixed by the reason, and there is no
 * cause, so neither can quote a CV, an advert or a reply.
 */
class AiException extends RuntimeException {

    enum Reason {
        /** The provider had a server error, couldn't be reached, didn't answer in time or sent an empty reply. */
        UNAVAILABLE("The AI provider returned an error", true),
        /** The provider refused the request, such as for a wrong key, an unknown model or a rate limit. */
        REJECTED("The AI provider rejected the request", false),
        INVALID_REPLY("The AI returned an invalid response", true),
        /** The same call with the same token limit would be cut off again. */
        CUT_OFF("The AI reply was cut off at its length limit", false),
        BUDGET_SPENT("The AI budget is used up", false),
        /** Replay mode only. */
        NOT_RECORDED("No saved response for this CV, advert, model and prompt. "
                + "Send the same request with AI_MODE=record first.", false);

        private final String message;
        private final boolean retryable;

        Reason(String message, boolean retryable) {
            this.message = message;
            this.retryable = retryable;
        }

        /** Whether the same call, made again at once, could succeed. */
        boolean retryable() {
            return retryable;
        }
    }

    private final Reason reason;

    AiException(Reason reason) {
        super(reason.message);
        this.reason = reason;
    }

    Reason reason() {
        return reason;
    }
}
