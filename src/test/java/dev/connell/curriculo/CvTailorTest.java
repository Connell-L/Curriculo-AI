package dev.connell.curriculo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.json.JsonMapper;

class CvTailorTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "Sorry, I can't help with that",
            "null",
            "{}",
            "{\"sections\": [null], \"matched\": [], \"gaps\": [], \"flags\": [], \"aiCheckCompleted\": false}",
            """
            {"sections": [{"heading": "CV", "entries": [{"bullets": [{"id": "p1", "original": "Sam"}]}]}],
             "matched": [], "gaps": [], "flags": [], "aiCheckCompleted": false}
            """
    })
    void rejectsAReplyThatIsNotACompleteCv(String reply) {
        var tailor = new CvTailor(request -> reply, new JsonMapper());

        assertThatThrownBy(() -> tailor.tailor(new TailorRequest("Sam Example", "Java developer")))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode())
                                .isEqualTo(HttpStatus.BAD_GATEWAY));
    }

    private static final String VALID =
            "{\"sections\": [], \"matched\": [], \"gaps\": [], \"flags\": [], \"aiCheckCompleted\": true}";

    @Test
    void retriesAnInvalidReplyOnceAndDoesNotTrustItsAiCheckClaim() {
        var replies = new ArrayDeque<>(List.of("not JSON", VALID));
        var tailor = new CvTailor(request -> replies.remove(), new JsonMapper());

        var response = tailor.tailor(new TailorRequest("Sam Example", "Java developer"));

        assertThat(replies).isEmpty();
        assertThat(response.aiCheckCompleted()).isFalse();
    }

    @ParameterizedTest
    @CsvSource({"502, 2", "503, 1"})
    void callsAtMostTwiceAndNotAgainOnceTheBudgetIsSpent(int status, int expectedCalls) {
        var calls = new AtomicInteger();
        var tailor = new CvTailor(request -> {
            calls.incrementAndGet();
            throw new ResponseStatusException(HttpStatus.valueOf(status));
        }, new JsonMapper());

        assertThatThrownBy(() -> tailor.tailor(new TailorRequest("Sam Example", "Java developer")))
                .isInstanceOf(ResponseStatusException.class);
        assertThat(calls).hasValue(expectedCalls);
    }
}
