package dev.connell.curriculo;

/**
 * A failed AI call, or a reply that can't be used. The message is fixed by the reason, and there is no
 * cause, so neither can quote a CV, an advert or a reply.
 */
class AiException extends RuntimeException {

    enum Reason {
        /** The provider failed, didn't answer in time or sent an empty reply. */
        UNAVAILABLE("The AI provider returned an error"),
        INVALID_REPLY("The AI returned an invalid response"),
        BUDGET_SPENT("The AI budget is used up"),
        /** Replay mode only. */
        NOT_RECORDED("No saved response for this CV, advert, model and prompt. "
                + "Send the same request with AI_MODE=record first.");

        private final String message;

        Reason(String message) {
            this.message = message;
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
