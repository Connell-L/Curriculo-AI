package dev.connell.curriculo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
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
            {"sections": [{"heading": "CV", "entries": [{"bullets": [
              {"id": "p1", "original": "Sam", "tailored": "Sam"}]}]}], "matched": [], "gaps": [],
             "flags": [{"partId": "p9", "claim": "Led", "reason": "Not in the CV"}], "aiCheckCompleted": false}
            """,
            // No parts at all.
            "{\"sections\": [], \"matched\": [], \"gaps\": [], \"flags\": [], \"aiCheckCompleted\": false}",
            """
            {"sections": [{"heading": "Experience", "entries": []}],
             "matched": [], "gaps": [], "flags": [], "aiCheckCompleted": false}
            """,
            """
            {"sections": [{"heading": "Experience", "entries": [
              {"employer": null, "dates": null, "qualification": null, "bullets": []}]}],
             "matched": [], "gaps": [], "flags": [], "aiCheckCompleted": false}
            """
    })
    void rejectsAReplyThatIsNotACompleteCv(String reply) {
        var cvTailor = tailor(client(request -> reply));

        assertThatThrownBy(() -> cvTailor.tailor(new TailorRequest("Sam Example", "Java developer")))
                .isInstanceOfSatisfying(AiException.class,
                        e -> assertThat(e.reason()).isEqualTo(AiException.Reason.INVALID_REPLY));
    }

    private static final String VALID = """
            {"sections": [{"heading": "CV", "entries": [{"bullets": [
              {"id": "p1", "original": "Sam Example", "tailored": "Sam Example"}]}]}],
             "matched": [], "gaps": [], "flags": [], "aiCheckCompleted": true}
            """;

    @Test
    void retriesAnInvalidReplyOnceAndDoesNotTrustItsAiCheckClaim() {
        // Reworded, so that there is something for the check to judge.
        var replies = new ArrayDeque<>(List.of("not JSON",
                VALID.replace("\"tailored\": \"Sam Example\"", "\"tailored\": \"Sam Example.\"")));
        var cvTailor = tailor(client(request -> replies.remove(), request -> "no check"));

        var response = cvTailor.tailor(new TailorRequest("Sam Example", "Java developer"));

        assertThat(replies).isEmpty();
        assertThat(response.aiCheckCompleted()).isFalse();
    }

    @ParameterizedTest
    @CsvSource({"UNAVAILABLE, 2", "INVALID_REPLY, 2", "REJECTED, 1", "CUT_OFF, 1", "BUDGET_SPENT, 1",
            "NOT_RECORDED, 1"})
    void retriesOnlyWhatASecondCallCouldFix(AiException.Reason reason, int expectedCalls) {
        var calls = new AtomicInteger();
        var cvTailor = tailor(client(request -> {
            calls.incrementAndGet();
            throw new AiException(reason);
        }));

        assertThatThrownBy(() -> cvTailor.tailor(new TailorRequest("Sam Example", "Java developer")))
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
        var cvTailor = tailor(client(request -> REWORDED, request -> {
            checked.set(request);
            return FLAG;
        }));

        var response = cvTailor.tailor(CV);

        assertThat(checked.get().cv()).isEqualTo(CV.cv());
        assertThat(checked.get().parts()).extracting(CheckRequest.Part::id).containsExactly("p1");
        assertThat(response.flags())
                .containsExactly(new TailorResponse.Flag("p1", "Led", "The original says helped"));
        assertThat(response.aiCheckCompleted()).isTrue();
    }

    @Test
    void skipsTheCheckWhenNothingWasRewordedOrMoved() {
        var unchanged = REWORDED.replace("Led Java services", "Helped maintain Java services");
        var checks = new AtomicInteger();
        var cvTailor = tailor(client(request -> unchanged, request -> {
            checks.incrementAndGet();
            return FLAG;
        }));

        var response = cvTailor.tailor(CV);

        assertThat(checks).hasValue(0);
        assertThat(response.aiCheckCompleted()).isTrue();
        assertThat(response.flags()).isEmpty();
    }

    @Test
    void sendsEachPartWithItsJobAndSendsMovedPartsEvenIfUnchanged() {
        var cv = new TailorRequest("""
                Experience
                Acme, 2010 to 2011
                Made tea
                Globex, 2011 to 2023
                Built Java services
                """, "Java developer");
        var moved = """
                {"sections": [{"heading": "Experience", "entries": [{
                  "employer": {"id": "p1", "original": "Acme", "tailored": "Acme"},
                  "dates": {"id": "p2", "original": "2010 to 2011", "tailored": "2010 to 2011"},
                  "bullets": [
                    {"id": "p3", "original": "Built Java services", "tailored": "Built Java services"},
                    {"id": "p4", "original": "Made tea", "tailored": "Made the tea"}]}]}],
                 "matched": [], "gaps": [], "flags": [], "aiCheckCompleted": false}
                """;
        var checked = new AtomicReference<CheckRequest>();
        var cvTailor = tailor(client(request -> moved, request -> {
            checked.set(request);
            return "{\"flags\": []}";
        }));

        var response = cvTailor.tailor(cv);

        assertThat(checked.get().parts()).containsExactly(
                new CheckRequest.Part("p3", "Built Java services", "Built Java services", "Acme",
                        "2010 to 2011", null),
                new CheckRequest.Part("p4", "Made tea", "Made the tea", "Acme", "2010 to 2011", null));
        assertThat(response.flags()).extracting(TailorResponse.Flag::partId).containsExactly("p3");
        assertThat(response.sections().getFirst().entries().getFirst().bullets().getFirst().original())
                .isEmpty();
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
        var cvTailor = tailor(client(request -> REWORDED, request -> {
            calls.incrementAndGet();
            return reply;
        }));

        var response = cvTailor.tailor(CV);

        assertThat(calls).hasValue(2);
        assertThat(response.aiCheckCompleted()).isFalse();
        assertThat(response.sections()).isNotEmpty();
        assertThat(response.flags()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({"UNAVAILABLE, 2", "REJECTED, 1", "CUT_OFF, 1", "BUDGET_SPENT, 1", "NOT_RECORDED, 1"})
    void keepsTheCodeChecksWhenTheCheckCallFails(AiException.Reason reason, int expectedCalls) {
        var calls = new AtomicInteger();
        var cvTailor = tailor(client(request -> REWORDED.replace("Led Java", "Led 7 Java"), request -> {
            calls.incrementAndGet();
            throw new AiException(reason);
        }));

        var response = cvTailor.tailor(CV);

        assertThat(calls).hasValue(expectedCalls);
        assertThat(response.aiCheckCompleted()).isFalse();
        assertThat(response.flags()).extracting(TailorResponse.Flag::claim).containsExactly("7");
    }

    @Test
    void retriesAFailedCheckOnce() {
        var replies = new ArrayDeque<>(List.of("not JSON", FLAG));
        var cvTailor = tailor(client(request -> REWORDED, request -> replies.remove()));

        assertThat(cvTailor.tailor(CV).aiCheckCompleted()).isTrue();
    }

    @Test
    void makesFourCallsAtMost() {
        var calls = new AtomicInteger();
        var tailorReplies = new ArrayDeque<>(List.of("not JSON", REWORDED));
        var cvTailor = tailor(client(request -> {
            calls.incrementAndGet();
            return tailorReplies.remove();
        }, request -> {
            calls.incrementAndGet();
            return "not JSON";
        }));

        assertThat(cvTailor.tailor(CV).aiCheckCompleted()).isFalse();
        assertThat(calls).hasValue(4);
    }

    @Test
    void retriesAReplyWithNoPartsOnce() {
        var empty = "{\"sections\": [], \"matched\": [], \"gaps\": [], \"flags\": [], \"aiCheckCompleted\": false}";
        var replies = new ArrayDeque<>(List.of(empty, VALID));
        var cvTailor = tailor(client(request -> replies.remove()));

        var response = cvTailor.tailor(new TailorRequest("Sam Example", "Java developer"));

        assertThat(replies).isEmpty();
        assertThat(response.sections()).isNotEmpty();
    }

    // Whatever the AI puts in leftOut, even something that isn't a list, the server works it out itself.
    @ParameterizedTest
    @ValueSource(strings = {"[\"Made up by the AI\"]", "\"nothing\"", "[null]", "null"})
    void listsWhatNoPartUsesAndNeverReadsTheListFromTheAi(String fromAi) {
        var reply = REWORDED.replace("\"gaps\": []", "\"gaps\": [], \"leftOut\": " + fromAi)
                // Made-up wording is blanked by the code check, so it doesn't use the line.
                .replace("\"original\": \"Sam Example\"", "\"original\": \"Dr Sam Example\"");
        var cvTailor = tailor(client(request -> reply));

        var response = cvTailor.tailor(new TailorRequest(
                "Sam Example\nHelped maintain Java services\nBSc Computer Science", "Java developer"));

        assertThat(response.leftOut()).containsExactly("Sam Example", "BSc Computer Science");
        assertThat(response.aiCheckCompleted()).isTrue();
    }

    @Test
    void listsWhatIsLeftOutWhenTheAiCheckFails() {
        var cvTailor = tailor(client(request -> REWORDED, request -> "not JSON"));

        var response = cvTailor.tailor(new TailorRequest(CV.cv() + "\nBSc Computer Science", "Java developer"));

        assertThat(response.aiCheckCompleted()).isFalse();
        assertThat(response.leftOut()).containsExactly("BSc Computer Science");
    }

    private static final TailorRequest TWO_JOBS = new TailorRequest("""
            Experience
            Acme, 2010 to 2011
            Made tea
            Wrote reports
            Globex, 2011 to 2023
            Built Java services
            Ran the Linux servers
            """, "Java developer with Kubernetes");

    /** p3 is as the CV has it, p4 gains a number, p5 is made up, p6 is another job's and p7 is reworded. */
    private static final String PARTS = """
            {"sections": [{"heading": "Experience", "entries": [{
              "employer": {"id": "p1", "original": "Acme", "tailored": "Acme"},
              "dates": {"id": "p2", "original": "2010 to 2011", "tailored": "2010 to 2011"},
              "bullets": [
                {"id": "p3", "original": "Made tea", "tailored": "Made tea"},
                {"id": "p4", "original": "Wrote reports", "tailored": "Wrote 40 reports"},
                {"id": "p5", "original": "Ran Kubernetes", "tailored": "Ran Kubernetes"},
                {"id": "p6", "original": "Built Java services", "tailored": "Built Java services"},
                {"id": "p7", "original": "Ran the Linux servers", "tailored": "Ran Kubernetes clusters"}]}]}],
             "matched": %s, "gaps": %s, "flags": [], "aiCheckCompleted": false}
            """;

    private static final String CLUSTERS_FLAG = """
            {"flags": [{"partId": "p7", "claim": "Kubernetes", "reason": "The original says Linux servers"}]}
            """;

    private static TailorResponse fit(String matched, String gaps) {
        return tailor(client(request -> PARTS.formatted(matched, gaps), request -> CLUSTERS_FLAG))
                .tailor(TWO_JOBS);
    }

    @Test
    void matchesARequirementWhoseNamedPartIsSupported() {
        var response = fit("[{\"requirement\": \"Tea making\", \"partId\": \"p3\"}]", "[\"Kubernetes\"]");

        assertThat(response.matched()).containsExactly("Tea making");
        assertThat(response.gaps()).containsExactly("Kubernetes");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            // No such part, none named, or an empty name.
            "\"partId\": \"p99\"", "\"partId\": null", "\"unused\": 0", "\"partId\": \"\"",
            // Flagged by code, with no matching original, moved from another job, and flagged by the AI.
            "\"partId\": \"p4\"", "\"partId\": \"p5\"", "\"partId\": \"p6\"", "\"partId\": \"p7\"",
    })
    void listsAMatchWithoutASupportedPartAsAGap(String part) {
        var response = fit("[{\"requirement\": \"Kubernetes\", " + part + "}]", "[\"Go\"]");

        assertThat(response.matched()).isEmpty();
        assertThat(response.gaps()).containsExactly("Go", "Kubernetes");
        // The rest of the reply stands.
        assertThat(response.sections()).isNotEmpty();
    }

    @Test
    void listsEachRequirementOnceAndNeverAsBothMatchedAndAGap() {
        var response = fit("""
                [{"requirement": "Java", "partId": "p99"}, {"requirement": "java.", "partId": "p3"},
                 {"requirement": "Java", "partId": "p1"}, {"requirement": "Docker", "partId": "p99"},
                 {"requirement": "docker", "partId": "p4"}, {"requirement": "Go", "partId": "p3"},
                 {"requirement": " ", "partId": "p3"}]""", "[\"Go\", \"GO\", \"Rust\"]");

        assertThat(response.matched()).containsExactly("java.");
        assertThat(response.gaps()).containsExactly("Go", "Rust", "Docker");
    }

    @Test
    void appliesTheCodeChecksToMatchesWhenTheAiCheckFails() {
        var matched = """
                [{"requirement": "Reports", "partId": "p4"}, {"requirement": "Tea", "partId": "p3"}]""";
        var cvTailor = tailor(client(request -> PARTS.formatted(matched, "[]"), request -> "not JSON"));

        var response = cvTailor.tailor(TWO_JOBS);

        assertThat(response.aiCheckCompleted()).isFalse();
        assertThat(response.matched()).containsExactly("Tea");
        assertThat(response.gaps()).containsExactly("Reports");
    }

    @Test
    void replacesAHeadingThatIsMadeUpAndStillListsWhatWasLeftOut() {
        var reply = VALID.replace("\"CV\"", "\"Certified AWS architect, 15 years, MSc\"");
        var cvTailor = tailor(client(request -> reply));

        var response = cvTailor.tailor(
                new TailorRequest("Sam Example\nWork history\nMade tea", "Java developer"));

        assertThat(response.sections()).extracting(TailorResponse.Section::heading).containsExactly("Other");
        assertThat(response.sections().getFirst().entries().getFirst().bullets())
                .extracting(TailorResponse.Part::tailored).containsExactly("Sam Example");
        assertThat(response.leftOut()).containsExactly("Work history", "Made tea");
    }

    // tailor-v1's form names no part, so the app mustn't accept it: nothing could be checked.
    @Test
    void rejectsMatchedRequirementsGivenAsPlainText() {
        var reply = VALID.replace("\"matched\": []", "\"matched\": [\"Kubernetes\"]");
        var cvTailor = tailor(client(request -> reply));

        assertThatThrownBy(() -> cvTailor.tailor(new TailorRequest("Sam Example", "Java developer")))
                .isInstanceOfSatisfying(AiException.class,
                        e -> assertThat(e.reason()).isEqualTo(AiException.Reason.INVALID_REPLY));
    }

    private static final Duration LIMIT = Duration.ofSeconds(110);

    private static CvTailor tailor(AiClient client) {
        return new CvTailor(client, new JsonMapper(), LIMIT);
    }

    /** A call that takes some seconds of a made-up clock, then fails or replies. */
    private record Step(int seconds, String reply) {}

    /** Runs the pipeline with calls that take the given times, and notes the time each was allowed. */
    private static final class Timed implements AiClient {

        private long nanos = 12345;
        private final ArrayDeque<Step> tailorSteps;
        private final ArrayDeque<Step> checkSteps;
        private final List<Long> tailorTimeLeft = new ArrayList<>();
        private final List<Long> checkTimeLeft = new ArrayList<>();

        Timed(List<Step> tailorSteps, List<Step> checkSteps) {
            this.tailorSteps = new ArrayDeque<>(tailorSteps);
            this.checkSteps = new ArrayDeque<>(checkSteps);
        }

        TailorResponse run() {
            return new CvTailor(this, new JsonMapper(), LIMIT, () -> nanos).tailor(CV);
        }

        @Override
        public String tailor(TailorRequest request, Duration timeLeft) {
            tailorTimeLeft.add(timeLeft.toSeconds());
            return take(tailorSteps.remove());
        }

        @Override
        public String check(CheckRequest request, Duration timeLeft) {
            checkTimeLeft.add(timeLeft.toSeconds());
            return take(checkSteps.remove());
        }

        /** A null reply is a failed call. */
        private String take(Step step) {
            nanos += Duration.ofSeconds(step.seconds()).toNanos();
            if (step.reply() == null) {
                throw new AiException(AiException.Reason.UNAVAILABLE);
            }
            return step.reply();
        }
    }

    @Test
    void givesEachCallTheTimeLeft() {
        var ai = new Timed(List.of(new Step(30, null), new Step(40, REWORDED)),
                List.of(new Step(5, null), new Step(5, FLAG)));

        assertThat(ai.run().aiCheckCompleted()).isTrue();
        assertThat(ai.tailorTimeLeft).containsExactly(110L, 80L);
        assertThat(ai.checkTimeLeft).containsExactly(40L, 35L);
    }

    @ParameterizedTest
    @CsvSource({"54, 2", "55, 1", "90, 1", "110, 1", "200, 1"})
    void skipsARetryThatWouldNotFit(int seconds, int expectedCalls) {
        var ai = new Timed(List.of(new Step(seconds, null), new Step(1, null)), List.of());

        assertThatThrownBy(ai::run)
                .isInstanceOfSatisfying(AiException.class,
                        e -> assertThat(e.reason()).isEqualTo(AiException.Reason.UNAVAILABLE));
        assertThat(ai.tailorTimeLeft).hasSize(expectedCalls);
    }

    @ParameterizedTest
    // The time tailoring takes, the time each check takes, and the checks made before time runs out.
    @CsvSource({"110, 1, 0", "100, 10, 1", "60, 30, 1"})
    void returnsTheCvAsPartlyCheckedIfTimeRunsOut(int tailoring, int checking, int checks) {
        var ai = new Timed(List.of(new Step(tailoring, REWORDED)),
                List.of(new Step(checking, null), new Step(checking, FLAG)));

        var response = ai.run();

        assertThat(response.aiCheckCompleted()).isFalse();
        assertThat(response.sections()).isNotEmpty();
        assertThat(ai.checkTimeLeft).hasSize(checks);
    }

    private static AiClient client(Function<TailorRequest, String> tailor) {
        return client(tailor, request -> "{\"flags\": []}");
    }

    private static AiClient client(Function<TailorRequest, String> tailor, Function<CheckRequest, String> check) {
        return new AiClient() {
            @Override
            public String tailor(TailorRequest request, Duration timeLeft) {
                return tailor.apply(request);
            }

            @Override
            public String check(CheckRequest request, Duration timeLeft) {
                return check.apply(request);
            }
        };
    }
}
