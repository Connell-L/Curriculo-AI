package dev.connell.curriculo;

import java.time.Duration;
import java.util.HashSet;
import java.util.List;
import java.util.function.Function;
import java.util.function.LongSupplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Service
public class CvTailor {

    private static final Logger log = LoggerFactory.getLogger(CvTailor.class);

    private final AiClient ai;
    private final JsonMapper json;
    private final Duration timeLimit;
    private final LongSupplier nanoTime;

    @Autowired
    public CvTailor(AiClient ai, JsonMapper json, @Value("${ai.time-limit}") Duration timeLimit) {
        this(ai, json, timeLimit, System::nanoTime);
    }

    /** Tests pass their own clock, so that they needn't wait. */
    CvTailor(AiClient ai, JsonMapper json, Duration timeLimit, LongSupplier nanoTime) {
        this.ai = ai;
        this.json = json;
        this.timeLimit = timeLimit;
        this.nanoTime = nanoTime;
    }

    /**
     * Tailors the CV, then checks the result: first in code, then with a second AI call if there is
     * anything for it to judge. The time limit covers both, and any retries. Last, it lists the lines of
     * the CV that the result leaves out.
     */
    public TailorResponse tailor(TailorRequest request) {
        long deadline = nanoTime.getAsLong() + timeLimit.toNanos();
        var tailored = retryOnce(deadline, timeLeft -> readCv(ai.tailor(request, timeLeft)));
        // Not checked by AI yet, whatever the reply claims.
        var checked = ClaimChecker.check(request.cv(), new TailorResponse(tailored.sections(),
                tailored.matched(), tailored.gaps(), tailored.flags(), false));
        var response = aiCheck(checkRequest(request.cv(), tailored, checked), checked, deadline);
        return new TailorResponse(response.sections(), response.matched(), response.gaps(), response.flags(),
                response.aiCheckCompleted(), LeftOut.lines(request.cv(), response.sections()));
    }

    /**
     * A call is retried once at most, and only if it could succeed the second time. The attempt is given
     * the time left, and isn't started if there is none.
     */
    private <T> T retryOnce(long deadline, Function<Duration, T> attempt) {
        long start = nanoTime.getAsLong();
        var timeLeft = Duration.ofNanos(deadline - start);
        if (!timeLeft.isPositive()) {
            throw new AiException(AiException.Reason.UNAVAILABLE);
        }
        try {
            return attempt.apply(timeLeft);
        } catch (AiException e) {
            long now = nanoTime.getAsLong();
            var retryTimeLeft = Duration.ofNanos(deadline - now);
            // A retry is the same call again, so it is taken to fit only if there is more time left than
            // the failed one took. A retry cut off by the limit might be paid for and give nothing.
            if (!e.reason().retryable() || retryTimeLeft.compareTo(Duration.ofNanos(now - start)) <= 0) {
                throw e;
            }
            return attempt.apply(retryTimeLeft);
        }
    }

    /**
     * There must be a part, or the CV would come back empty. Part IDs must be unique, or accepting one part
     * would accept another, and flags must point to a part.
     */
    private TailorResponse readCv(String reply) {
        var response = read(reply, TailorResponse.class);
        var ids = new HashSet<String>();
        if (!parts(response).allMatch(part -> ids.add(part.id())) || ids.isEmpty()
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
     * The parts for the AI to judge. Unchanged parts can't be exaggerated, and parts with no original are
     * already flagged. A moved part is judged even if unchanged, and the code check has blanked its
     * original, so that comes from the tailoring reply.
     */
    private static CheckRequest checkRequest(String cv, TailorResponse tailored, TailorResponse checked) {
        var moved = checked.flags().stream()
                .filter(flag -> flag.reason().equals(ClaimChecker.MOVED))
                .map(TailorResponse.Flag::partId)
                .collect(Collectors.toSet());
        var originals = parts(tailored)
                .collect(Collectors.toMap(TailorResponse.Part::id, TailorResponse.Part::original));
        var parts = checked.sections().stream()
                .flatMap(section -> section.entries().stream())
                .flatMap(entry -> TailorResponse.parts(List.of(new TailorResponse.Section("", List.of(entry))))
                        .filter(part -> moved.contains(part.id())
                                || !part.original().isEmpty() && !part.tailored().equals(part.original()))
                        .map(part -> new CheckRequest.Part(part.id(),
                                moved.contains(part.id()) ? originals.get(part.id()) : part.original(),
                                part.tailored(), supported(entry.employer()), supported(entry.dates()),
                                supported(entry.qualification()))))
                .toList();
        return new CheckRequest(cv, parts);
    }

    private static String supported(TailorResponse.Part part) {
        return part == null || part.original().isEmpty() ? null : part.original();
    }

    /**
     * Adds the AI check's flags. If the check fails for any reason, the response is returned as it was,
     * with aiCheckCompleted false, so that the user still gets the CV.
     */
    private TailorResponse aiCheck(CheckRequest request, TailorResponse response, long deadline) {
        if (request.parts().isEmpty()) {
            return checkedByAi(response, response.flags());
        }
        var ids = request.parts().stream().map(CheckRequest.Part::id).collect(Collectors.toSet());
        try {
            var reply = retryOnce(deadline, timeLeft -> {
                var answer = read(ai.check(request, timeLeft), CheckReply.class);
                // Every flag must say which part it means and why.
                if (!answer.flags().stream()
                        .allMatch(flag -> ids.contains(flag.partId()) && !flag.reason().isBlank())) {
                    throw invalidReply();
                }
                return answer;
            });
            var flags = Stream.concat(response.flags().stream(), reply.flags().stream()).toList();
            return checkedByAi(response, flags);
        } catch (RuntimeException e) {
            // Only the type is logged: the message can quote the CV.
            log.warn("AI check failed: error={}", e.getClass().getSimpleName());
            return response;
        }
    }

    private static TailorResponse checkedByAi(TailorResponse response, List<TailorResponse.Flag> flags) {
        return new TailorResponse(response.sections(), response.matched(), response.gaps(), flags, true);
    }

    private static Stream<TailorResponse.Part> parts(TailorResponse response) {
        return TailorResponse.parts(response.sections());
    }

    private static AiException invalidReply() {
        return new AiException(AiException.Reason.INVALID_REPLY);
    }
}
