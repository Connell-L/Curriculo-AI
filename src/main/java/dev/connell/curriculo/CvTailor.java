package dev.connell.curriculo;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Service
public class CvTailor {

    private static final Logger log = LoggerFactory.getLogger(CvTailor.class);

    private final AiClient ai;
    private final JsonMapper json;

    public CvTailor(AiClient ai, JsonMapper json) {
        this.ai = ai;
        this.json = json;
    }

    /** Tailors the CV, then checks the result: first in code, then with a second AI call. */
    public TailorResponse tailor(TailorRequest request) {
        var tailored = retryOnce(() -> readCv(ai.tailor(request)));
        // Not checked by AI yet, whatever the reply claims.
        var checked = ClaimChecker.check(request.cv(), new TailorResponse(tailored.sections(),
                tailored.matched(), tailored.gaps(), tailored.flags(), false));
        return aiCheck(request.cv(), checked);
    }

    /** A failed call or an invalid reply is retried once. A spent budget isn't, as it would fail again. */
    private <T> T retryOnce(Supplier<T> attempt) {
        try {
            return attempt.get();
        } catch (ResponseStatusException e) {
            if (e.getStatusCode() != HttpStatus.BAD_GATEWAY) {
                throw e;
            }
            return attempt.get();
        }
    }

    /** Part IDs must be unique, or accepting one part would accept another, and flags must point to a part. */
    private TailorResponse readCv(String reply) {
        var response = read(reply, TailorResponse.class);
        var ids = new HashSet<String>();
        if (!parts(response).allMatch(part -> ids.add(part.id()))
                || !response.flags().stream().allMatch(flag -> ids.contains(flag.partId()))) {
            throw invalidReply();
        }
        return response;
    }

    private <T> T read(String reply, Class<T> type) {
        try {
            var value = json.readValue(reply, type);
            if (value != null) {
                return value;
            }
        } catch (JacksonException e) {
            // Dropped, not logged: its message can quote the reply, which contains the CV.
        }
        throw invalidReply();
    }

    /**
     * Adds the AI check's flags. If the check fails for any reason, the response is returned as it was,
     * with aiCheckCompleted false, so that the user still gets the CV.
     */
    private TailorResponse aiCheck(String cv, TailorResponse response) {
        // Unchanged parts can't be exaggerated, and parts with no original are already flagged.
        var request = new CheckRequest(cv, parts(response)
                .filter(part -> !part.original().isEmpty() && !part.tailored().equals(part.original()))
                .toList());
        var ids = request.parts().stream().map(TailorResponse.Part::id).collect(Collectors.toSet());
        try {
            var reply = retryOnce(() -> {
                var answer = read(ai.check(request), CheckReply.class);
                // Every flag must say which part it means and why.
                if (!answer.flags().stream()
                        .allMatch(flag -> ids.contains(flag.partId()) && !flag.reason().isBlank())) {
                    throw invalidReply();
                }
                return answer;
            });
            var flags = Stream.concat(response.flags().stream(), reply.flags().stream()).toList();
            return new TailorResponse(response.sections(), response.matched(), response.gaps(), flags, true);
        } catch (RuntimeException e) {
            // Only the type is logged: the message can quote the CV.
            log.warn("AI check failed: error={}", e.getClass().getSimpleName());
            return response;
        }
    }

    private static Stream<TailorResponse.Part> parts(TailorResponse response) {
        return response.sections().stream()
                .flatMap(section -> section.entries().stream())
                .flatMap(entry -> Stream.concat(
                        Stream.of(entry.employer(), entry.dates(), entry.qualification()),
                        entry.bullets().stream()))
                .filter(Objects::nonNull);
    }

    private static ResponseStatusException invalidReply() {
        return new ResponseStatusException(HttpStatus.BAD_GATEWAY, "The AI returned an invalid response");
    }
}
