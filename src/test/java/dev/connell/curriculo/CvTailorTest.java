package dev.connell.curriculo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayDeque;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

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
            """,
            // Two parts with the same ID.
            """
            {"sections": [{"heading": "CV", "entries": [{"bullets": [
              {"id": "p1", "original": "Sam", "tailored": "Sam"},
              {"id": "p1", "original": "Example", "tailored": "Example"}]}]}],
             "matched": [], "gaps": [], "flags": [], "aiCheckCompleted": false}
            """,
            // A flag for a part that isn't there.
            """
            {"sections": [], "matched": [], "gaps": [],
             "flags": [{"partId": "p1", "claim": "Led", "reason": "Not in the CV"}], "aiCheckCompleted": false}
            """
    })
    void rejectsAReplyThatIsNotACompleteCv(String reply) {
        var tailor = new CvTailor(client(request -> reply), new JsonMapper());

        assertThatThrownBy(() -> tailor.tailor(new TailorRequest("Sam Example", "Java developer")))
                .isInstanceOfSatisfying(AiException.class,
                        e -> assertThat(e.reason()).isEqualTo(AiException.Reason.INVALID_REPLY));
    }

    private static final String VALID =
            "{\"sections\": [], \"matched\": [], \"gaps\": [], \"flags\": [], \"aiCheckCompleted\": true}";

    @Test
    void retriesAnInvalidReplyOnceAndDoesNotTrustItsAiCheckClaim() {
        var replies = new ArrayDeque<>(List.of("not JSON", VALID));
        var tailor = new CvTailor(client(request -> replies.remove(), request -> "no check"), new JsonMapper());

        var response = tailor.tailor(new TailorRequest("Sam Example", "Java developer"));

        assertThat(replies).isEmpty();
        assertThat(response.aiCheckCompleted()).isFalse();
    }

    @ParameterizedTest
    @CsvSource({"UNAVAILABLE, 2", "INVALID_REPLY, 2", "REJECTED, 1", "CUT_OFF, 1", "BUDGET_SPENT, 1",
            "NOT_RECORDED, 1"})
    void retriesOnlyWhatASecondCallCouldFix(AiException.Reason reason, int expectedCalls) {
        var calls = new AtomicInteger();
        var tailor = new CvTailor(client(request -> {
            calls.incrementAndGet();
            throw new AiException(reason);
        }), new JsonMapper());

        assertThatThrownBy(() -> tailor.tailor(new TailorRequest("Sam Example", "Java developer")))
                .isInstanceOf(AiException.class);
        assertThat(calls).hasValue(expectedCalls);
    }

    private static final String REWORDED = """
            {"sections": [{"heading": "CV", "entries": [{"bullets": [
              {"id": "p1", "original": "Helped maintain Java services", "tailored": "Led Java services"},
              {"id": "p2", "original": "Sam Example", "tailored": "Sam Example"}]}]}],
             "matched": [], "gaps": [], "flags": [], "aiCheckCompleted": false}
            """;
    private static final String FLAG =
            "{\"flags\": [{\"partId\": \"p1\", \"claim\": \"Led\", \"reason\": \"The original says helped\"}]}";
    private static final TailorRequest CV =
            new TailorRequest("Sam Example\nHelped maintain Java services", "Java developer");

    @Test
    void sendsOnlyRewordedPartsToTheCheckAndAddsItsFlags() {
        var checked = new AtomicReference<CheckRequest>();
        var tailor = new CvTailor(client(request -> REWORDED, request -> {
            checked.set(request);
            return FLAG;
        }), new JsonMapper());

        var response = tailor.tailor(CV);

        assertThat(checked.get().cv()).isEqualTo(CV.cv());
        assertThat(checked.get().parts()).extracting(TailorResponse.Part::id).containsExactly("p1");
        assertThat(response.flags())
                .containsExactly(new TailorResponse.Flag("p1", "Led", "The original says helped"));
        assertThat(response.aiCheckCompleted()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "not JSON",
            "null",
            "{}",
            "{\"flags\": [{\"partId\": \"p1\", \"claim\": \"Led\"}]}",
            "{\"flags\": [{\"partId\": \"p1\", \"claim\": \"Led\", \"reason\": \" \"}]}",
            "{\"flags\": [{\"partId\": \"p9\", \"claim\": \"Led\", \"reason\": \"No such part\"}]}"
    })
    void returnsTheCvAsNotFullyCheckedIfTheCheckReplyIsInvalidTwice(String reply) {
        var calls = new AtomicInteger();
        var tailor = new CvTailor(client(request -> REWORDED, request -> {
            calls.incrementAndGet();
            return reply;
        }), new JsonMapper());

        var response = tailor.tailor(CV);

        assertThat(calls).hasValue(2);
        assertThat(response.aiCheckCompleted()).isFalse();
        assertThat(response.sections()).isNotEmpty();
        assertThat(response.flags()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"UNAVAILABLE, 2", "REJECTED, 1", "CUT_OFF, 1", "BUDGET_SPENT, 1", "NOT_RECORDED, 1"})
    void keepsTheCodeChecksWhenTheCheckCallFails(AiException.Reason reason, int expectedCalls) {
        var calls = new AtomicInteger();
        var tailor = new CvTailor(client(request -> REWORDED.replace("Led Java", "Led 7 Java"), request -> {
            calls.incrementAndGet();
            throw new AiException(reason);
        }), new JsonMapper());

        var response = tailor.tailor(CV);

        assertThat(calls).hasValue(expectedCalls);
        assertThat(response.aiCheckCompleted()).isFalse();
        assertThat(response.flags()).extracting(TailorResponse.Flag::claim).containsExactly("7");
    }

    @Test
    void retriesAFailedCheckOnce() {
        var replies = new ArrayDeque<>(List.of("not JSON", FLAG));
        var tailor = new CvTailor(client(request -> REWORDED, request -> replies.remove()), new JsonMapper());

        assertThat(tailor.tailor(CV).aiCheckCompleted()).isTrue();
    }

    @Test
    void makesFourCallsAtMost() {
        var calls = new AtomicInteger();
        var tailorReplies = new ArrayDeque<>(List.of("not JSON", REWORDED));
        var tailor = new CvTailor(client(request -> {
            calls.incrementAndGet();
            return tailorReplies.remove();
        }, request -> {
            calls.incrementAndGet();
            return "not JSON";
        }), new JsonMapper());

        assertThat(tailor.tailor(CV).aiCheckCompleted()).isFalse();
        assertThat(calls).hasValue(4);
    }

    private static AiClient client(Function<TailorRequest, String> tailor) {
        return client(tailor, request -> "{\"flags\": []}");
    }

    private static AiClient client(Function<TailorRequest, String> tailor, Function<CheckRequest, String> check) {
        return new AiClient() {
            @Override
            public String tailor(TailorRequest request) {
                return tailor.apply(request);
            }

            @Override
            public String check(CheckRequest request) {
                return check.apply(request);
            }
        };
    }
}
