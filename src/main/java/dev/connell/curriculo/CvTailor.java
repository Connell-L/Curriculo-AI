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

    public TailorResponse tailor(TailorRequest request) {
        String reply = ai.tailor(request);
        try {
            var response = json.readValue(reply, TailorResponse.class);
            if (response != null) {
                return ClaimChecker.check(request.cv(), response);
            }
        } catch (JacksonException e) {
            // Dropped, not logged: its message can quote the reply, which contains the CV.
        }
        throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The AI returned an invalid response");
    }
}
