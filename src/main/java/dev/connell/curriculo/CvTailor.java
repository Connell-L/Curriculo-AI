package dev.connell.curriculo;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Service
public class CvTailor {

    private final AiClient ai;
    private final JsonMapper json;

    public CvTailor(AiClient ai, JsonMapper json) {
        this.ai = ai;
        this.json = json;
    }

    /** A failed call or an invalid reply is retried once. A spent budget isn't, as it would fail again. */
    public TailorResponse tailor(TailorRequest request) {
        try {
            return attempt(request);
        } catch (ResponseStatusException e) {
            if (e.getStatusCode() != HttpStatus.BAD_GATEWAY) {
                throw e;
            }
            return attempt(request);
        }
    }

    private TailorResponse attempt(TailorRequest request) {
        String reply = ai.tailor(request);
        try {
            var response = json.readValue(reply, TailorResponse.class);
            if (response != null) {
                // There is no AI check yet, whatever the reply claims.
                return ClaimChecker.check(request.cv(), new TailorResponse(response.sections(),
                        response.matched(), response.gaps(), response.flags(), false));
            }
        } catch (JacksonException e) {
            // Dropped, not logged: its message can quote the reply, which contains the CV.
        }
        throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The AI returned an invalid response");
    }
}
