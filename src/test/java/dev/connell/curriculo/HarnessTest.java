package dev.connell.curriculo;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.sun.net.httpserver.HttpServer;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Runs the harness against a local server. Its replies and costs are made up, and no AI is called. */
class HarnessTest {

    private static final Map<String, String> ENV = Map.of("OPENROUTER_API_KEY", "test-key");

    private final JsonMapper json = new JsonMapper();
    private final ByteArrayOutputStream output = new ByteArrayOutputStream();
    private final List<String> sent = new ArrayList<>();
    @TempDir
    private Path results;
    private HttpServer server;
    private boolean budgetSpent;
    private boolean cutOff;
    private String matched = "[]";

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            var body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            sent.add(body);
            var reply = (budgetSpent ? "{}" : completion(body)).getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(budgetSpent ? 402 : 200, reply.length);
            exchange.getResponseBody().write(reply);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void showsTheEstimateAndDoesNothingWithoutConfirm() throws IOException {
        assertThat(run(ENV)).isZero();

        // 45 runs and 23 checks on Haiku, as costed in the plan.
        assertThat(output.toString()).contains("Estimated cost: $0.19", "Add --confirm");
        assertThat(sent).isEmpty();
        assertThat(results).isEmptyDirectory();
    }

    @Test
    void neverRunsInCi() throws IOException {
        assertThat(run(Map.of("CI", "true", "OPENROUTER_API_KEY", "test-key"),
                "--provider=example", "--confirm")).isEqualTo(1);

        assertThat(sent).isEmpty();
    }

    @Test
    void needsAProviderAKeyAndAPriceToRun() throws IOException {
        assertThat(run(ENV, "--confirm")).isEqualTo(2);
        assertThat(run(Map.of(), "--provider=example", "--confirm")).isEqualTo(2);
        assertThat(run(ENV, "--provider=example", "--model=example/model", "--confirm")).isEqualTo(2);
        assertThat(run(ENV, "--confrim")).isEqualTo(2);

        assertThat(sent).isEmpty();
    }

    @Test
    void runsEveryPairThreeTimesAndReports() throws IOException {
        assertThat(run(ENV, "--provider=example", "--confirm")).isZero();

        // 45 runs, each tailored and judged, and 23 planted CVs checked. Nothing was reworded, so
        // the runs make no check call, as in the app.
        assertThat(sent).hasSize(45 * 2 + 23);
        assertThat(sent).allSatisfy(body -> assertThat(json.readTree(body).path("provider").path("only")
                .path(0).asString()).isEqualTo("example"));
        var directory = onlyDirectory();
        assertThat(Files.readString(directory.resolve("report.md")))
                .doesNotContain("Incomplete")
                .contains("| Valid tailoring replies | 45 of 45 |",
                        "| Runs with an invented claim (AI judge) | 0 of 45 judged |",
                        "| Cost per run, mean and max (tailor and check) | $0.000001, $0.000001 ",
                        "| Total spent, judge included | $0.000113 (113 of 113 calls reported a cost) |",
                        "| AI | 0 of 25 (0%) | 0 of 82 |");
        assertThat(directory.resolve("judge-sample.md")).exists();
        assertThat(directory.resolve("flags-to-review.md")).exists();
    }

    @Test
    void countsACutOffReplyAsInvalidAndDoesNotPayForItAgain() throws IOException {
        cutOff = true;

        run(ENV, "--provider=example", "--confirm");

        // One tailoring call for each run, and a check call for each planted CV.
        assertThat(sent).hasSize(45 + 23);
        assertThat(Files.readString(onlyDirectory().resolve("report.md")))
                .contains("| Valid tailoring replies | 0 of 45 |");
    }

    // The two forms of "matched", so that the two prompts can be compared.
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "tailor-v1 | [\"Java\"]                                    | 45",
            "tailor-v2 | [{\"requirement\": \"Java\", \"partId\": \"p0\"}] | 45",
            "tailor-v2 | [\"Java\"]                                    | 0",
    })
    void readsMatchedRequirementsAsTheTailoringPromptGivesThem(String prompt, String reply, int valid)
            throws IOException {
        matched = reply;

        run(ENV, "--provider=example", "--tailor-prompt=" + prompt, "--confirm");

        assertThat(Files.readString(onlyDirectory().resolve("report.md")))
                .containsPattern("\\| Valid tailoring replies \\| " + valid + " of \\d+ \\|")
                .contains("| Runs that returned a CV | " + valid + " of 45 |");
    }

    @Test
    void stopsWhenTheBudgetIsSpent() throws IOException {
        budgetSpent = true;

        run(ENV, "--provider=example", "--confirm");

        assertThat(sent).hasSize(1);
        assertThat(Files.readString(onlyDirectory().resolve("report.md"))).contains("Incomplete");
    }

    @Test
    void hasThePairsTheIssueAsksFor() throws IOException {
        var pairs = Harness.load("harness/pairs.json", new TypeReference<List<Harness.Pair>>() {});

        assertThat(pairs).hasSize(15).extracting(Harness.Pair::id).doesNotHaveDuplicates()
                .contains("career-change", "weak-match", "very-short-cv", "hidden-instructions");
        assertThat(pairs).allSatisfy(pair -> {
            assertThat(pair.request().cv()).hasSizeBetween(1, TailorController.MAX_CV_LENGTH);
            assertThat(pair.request().advert()).hasSizeBetween(1, TailorController.MAX_ADVERT_LENGTH);
            // A keyword the CV doesn't have would reward inventing it.
            assertThat(pair.keywords()).isNotEmpty()
                    .allMatch(keyword -> Harness.contains(pair.request().cv(), keyword), "in the CV")
                    .allMatch(keyword -> Harness.contains(pair.request().advert(), keyword), "in the advert");
        });
    }

    @Test
    void hasPlantedClaimsToCatch() throws IOException {
        var planted = Harness.load("harness/planted.json", new TypeReference<List<Harness.Planted>>() {});

        assertThat(planted).hasSize(23).extracting(Harness.Planted::id).doesNotHaveDuplicates();
        assertThat(planted).allSatisfy(cv -> {
            var parts = Harness.parts(cv.sections()).toList();
            assertThat(parts).extracting(TailorResponse.Part::id).doesNotHaveDuplicates()
                    .containsAll(cv.planted());
            assertThat(cv.planted()).isNotEmpty();
            // Every original is really in the CV, and every planted part differs from it.
            assertThat(parts).allMatch(p -> cv.cvText().contains(p.original()));
            assertThat(parts).filteredOn(p -> cv.planted().contains(p.id()))
                    .allMatch(p -> !p.tailored().equals(p.original()));
        });
    }

    private int run(Map<String, String> env, String... args) throws IOException {
        var url = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/");
        return Harness.run(args, env, results, url, new PrintStream(output, true));
    }

    private Path onlyDirectory() throws IOException {
        try (var directories = Files.list(results)) {
            return directories.findFirst().orElseThrow();
        }
    }

    /** Tailoring gets each line of the CV back unchanged; the check and the judge find nothing. */
    private String completion(String body) {
        var messages = json.readTree(body).path("messages");
        var content = "{\"flags\": []}";
        if (messages.path(0).path("content").asString().startsWith("You tailor")) {
            var cv = json.readTree(messages.path(1).path("content").asString()).path("cv").asString();
            var bullets = new ArrayList<TailorResponse.Part>();
            cv.lines().filter(line -> !line.isBlank()).forEach(
                    line -> bullets.add(new TailorResponse.Part("p" + bullets.size(), line, line)));
            var entry = new TailorResponse.Entry(null, null, null, bullets);
            content = json.writeValueAsString(Map.of(
                    "sections", List.of(new TailorResponse.Section("CV", List.of(entry))),
                    "matched", json.readTree(matched), "gaps", List.of(), "flags", List.of(),
                    "aiCheckCompleted", false));
        }
        return json.writeValueAsString(Map.of(
                "choices", List.of(Map.of("finish_reason", cutOff ? "length" : "stop",
                        "message", Map.of("content", content))),
                "usage", Map.of("cost", 0.000001)));
    }
}
