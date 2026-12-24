package dev.connell.curriculo;

import java.io.IOException;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.springframework.core.io.ClassPathResource;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/**
 * The test harness: compares models and prompts on made-up CVs. It costs money, so it prints an estimate
 * and does nothing else without {@code --confirm}, and it refuses to run in CI. It isn't a test; see
 * "Test harness" in docs/architecture.md for how to run it.
 */
public final class Harness {

    static final int RUNS_PER_PAIR = 3;
    static final String JUDGE_VERSION = "judge-v1";
    /**
     * The harness compares models, so the app's time limit mustn't cut off slow ones. Each call still has
     * a timeout.
     */
    private static final Duration NO_TIME_LIMIT = Duration.ofDays(1);
    private static final String HAIKU = "anthropic/claude-haiku-5.5";

    /** US dollars per million input and output tokens, from the plan. Check them before trusting an estimate. */
    private static final Map<String, double[]> PRICES = Map.of(
            HAIKU, new double[] {0.10, 0.50},
            "anthropic/claude-sonnet-5.6", new double[] {2.00, 10.00},
            "anthropic/claude-opus-5.6", new double[] {4.00, 20.00});

    // The plan's estimates of input and output tokens for each call, and OpenRouter's reported fee.
    private static final int[] TAILOR_TOKENS = {3000, 3500};
    private static final int[] CHECK_TOKENS = {3000, 1000};
    private static final double FEE = 1.055;

    private static final int SAMPLE_PER_VERDICT = 10;

    record Pair(String id, List<String> cv, List<String> advert, List<String> keywords) {
        TailorRequest request() {
            return new TailorRequest(String.join("\n", cv), String.join("\n", advert));
        }
    }

    /** A tailored CV written by hand, in which the parts named in {@code planted} make false claims. */
    record Planted(String id, List<String> cv, List<TailorResponse.Section> sections, List<String> planted) {
        String cvText() {
            return String.join("\n", cv);
        }
    }

    /** What the judge reads. */
    record JudgeRequest(String cv, List<TailorResponse.Section> sections) {}

    /** One tailoring of one pair. The response is null if it failed, and invented if it wasn't judged. */
    record Run(String pair, int attempt, TailorResponse response, long millis, BigDecimal cost,
            List<TailorResponse.Flag> invented) {}

    /** The flags each check raised on one planted CV. {@code ai} is null if the AI check didn't run. */
    record Catch(Planted cv, List<TailorResponse.Flag> code, List<TailorResponse.Flag> ai) {}

    record Settings(String model, String checkModel, String judgeModel, String provider,
            String tailorPrompt, String checkPrompt, boolean confirm) {}

    private static final JsonMapper JSON = new JsonMapper();

    public static void main(String[] args) throws IOException {
        System.exit(run(args, System.getenv(), Path.of("harness-results"),
                URI.create("https://openrouter.ai/api/v1/chat/completions"), System.out));
    }

    /** Returns the exit code. */
    static int run(String[] args, Map<String, String> env, Path results, URI url, PrintStream out)
            throws IOException {
        if (env.containsKey("CI")) {
            out.println("The harness costs money, so it never runs in CI (the CI variable is set).");
            return 1;
        }
        Settings settings;
        try {
            settings = settings(args);
        } catch (IllegalArgumentException e) {
            out.println(e.getMessage());
            return 2;
        }
        var pairs = load("harness/pairs.json", new TypeReference<List<Pair>>() {});
        var planted = load("harness/planted.json", new TypeReference<List<Planted>>() {});
        var estimate = estimate(settings, pairs.size(), planted.size());
        out.printf("%d pairs x %d runs, and %d CVs with planted claims.%n",
                pairs.size(), RUNS_PER_PAIR, planted.size());
        out.println("Estimated cost: " + (estimate == null
                ? "unknown, as there's no price for one of the models (add it to Harness.PRICES)"
                : "$%.2f from estimated token counts; retries could double it".formatted(estimate)));
        if (!settings.confirm()) {
            out.println("Nothing was run. Add --confirm to run it.");
            return 0;
        }
        var key = env.getOrDefault("OPENROUTER_API_KEY", "");
        if (estimate == null || settings.provider().isBlank() || key.isBlank()) {
            out.println("A run needs a price for each model, --provider=<slug> and OPENROUTER_API_KEY.");
            return 2;
        }

        var directory = results.resolve(
                LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")));
        var client = new OpenRouterAiClient(JSON, url, key, settings.model(), settings.checkModel(), 12_000,
                Duration.ofSeconds(180), "live", new Recordings(JSON, directory));
        client.provider = settings.provider();
        new Session(client, settings, out).execute(pairs, planted, directory);
        return 0;
    }

    private static Settings settings(String[] args) {
        var values = new LinkedHashMap<String, String>(Map.of(
                "model", HAIKU, "check-model", HAIKU, "judge-model", HAIKU, "provider", "",
                "tailor-prompt", PromptVersions.TAILOR,
                "check-prompt", PromptVersions.CHECK));
        boolean confirm = false;
        for (var arg : args) {
            if (arg.equals("--confirm")) {
                confirm = true;
                continue;
            }
            var option = arg.split("=", 2);
            var name = option[0].replaceFirst("^--", "");
            if (!option[0].startsWith("--") || option.length < 2 || !values.containsKey(name)) {
                throw new IllegalArgumentException("Unknown argument " + arg + ". Use --confirm or --<name>=<value>,"
                        + " where <name> is one of " + values.keySet().stream().sorted().toList());
            }
            values.put(name, option[1]);
        }
        return new Settings(values.get("model"), values.get("check-model"), values.get("judge-model"),
                values.get("provider"), values.get("tailor-prompt"), values.get("check-prompt"), confirm);
    }

    /** Null if a model has no price. The judge is assumed to use as many tokens as the check. */
    static Double estimate(Settings settings, int pairs, int planted) {
        var tailor = price(settings.model(), TAILOR_TOKENS);
        var check = price(settings.checkModel(), CHECK_TOKENS);
        var judge = price(settings.judgeModel(), CHECK_TOKENS);
        if (tailor == null || check == null || judge == null) {
            return null;
        }
        return pairs * RUNS_PER_PAIR * (tailor + check + judge) + planted * check;
    }

    private static Double price(String model, int[] tokens) {
        var price = PRICES.get(model);
        return price == null ? null : (tokens[0] * price[0] + tokens[1] * price[1]) / 1_000_000 * FEE;
    }

    static <T> T load(String resource, TypeReference<T> type) throws IOException {
        return JSON.readValue(text(resource), type);
    }

    private static String text(String resource) throws IOException {
        return new ClassPathResource(resource).getContentAsString(StandardCharsets.UTF_8);
    }

    /** One paid run. It is the pipeline's AiClient, so that it can count what each call returns and costs. */
    private static final class Session implements AiClient {

        private final OpenRouterAiClient client;
        private final Settings settings;
        private final PrintStream out;
        private final String tailorPrompt;
        private final String checkPrompt;
        private final String judgePrompt;

        private final List<Run> runs = new ArrayList<>();
        private final List<Catch> catches = new ArrayList<>();
        private int calls;
        private int pricedCalls;
        private BigDecimal spent = BigDecimal.ZERO;
        private int tailorReplies;
        private int validReplies;
        private boolean budgetSpent;
        /** While a planted CV is being checked, its hand-written reply stands in for the tailoring call. */
        private String plantedReply;

        Session(OpenRouterAiClient client, Settings settings, PrintStream out) throws IOException {
            this.client = client;
            this.settings = settings;
            this.out = out;
            tailorPrompt = text("prompts/" + settings.tailorPrompt() + ".txt");
            checkPrompt = text("prompts/" + settings.checkPrompt() + ".txt");
            judgePrompt = text("harness/" + JUDGE_VERSION + ".txt");
            client.onUsage = usage -> {
                if (usage.costUsd() != null) {
                    pricedCalls++;
                    spent = spent.add(usage.costUsd());
                }
            };
        }

        @Override
        public String tailor(TailorRequest request, Duration timeLeft) {
            if (plantedReply != null) {
                return plantedReply;
            }
            String reply;
            try {
                reply = call(settings.model(), tailorPrompt, settings.tailorPrompt(), request, timeLeft);
            } catch (AiException e) {
                // A cut-off reply was still a reply, and not a valid one.
                if (e.reason() == AiException.Reason.CUT_OFF) {
                    tailorReplies++;
                }
                throw e;
            }
            tailorReplies++;
            if (isValid(reply)) {
                validReplies++;
            }
            return reply;
        }

        /** tailor-v1 gives matched requirements as plain text, and is read that way so it can be compared. */
        private boolean namesParts() {
            return !settings.tailorPrompt().equals("tailor-v1");
        }

        private boolean isValid(String reply) {
            try {
                return TailorReply.read(JSON, reply, namesParts()) != null;
            } catch (RuntimeException e) {
                return false;
            }
        }

        @Override
        public String check(CheckRequest request, Duration timeLeft) {
            return call(settings.checkModel(), checkPrompt, settings.checkPrompt(), request, timeLeft);
        }

        private String call(String model, String prompt, String version, Object request, Duration timeLeft) {
            calls++;
            try {
                return client.call(model, prompt, version, request, timeLeft);
            } catch (AiException e) {
                // The pipeline hides a failed check, so note a spent budget here.
                budgetSpent |= e.reason() == AiException.Reason.BUDGET_SPENT;
                throw e;
            }
        }

        void execute(List<Pair> pairs, List<Planted> planted, Path directory) throws IOException {
            var tailor = new CvTailor(this, JSON, NO_TIME_LIMIT);
            tailor.matchesNameParts = namesParts();
            Files.createDirectories(directory);
            for (var cv : planted) {
                if (budgetSpent) {
                    break;
                }
                out.println("Checking planted CV " + cv.id());
                catches.add(catchClaims(tailor, cv));
                save(directory, pairs, planted);
            }
            for (var pair : pairs) {
                for (int attempt = 1; attempt <= RUNS_PER_PAIR && !budgetSpent; attempt++) {
                    out.println("Tailoring " + pair.id() + ", run " + attempt);
                    runs.add(tailorOnce(tailor, pair, attempt));
                    // Saved as it goes, so that a stopped run keeps what was paid for.
                    save(directory, pairs, planted);
                }
            }
            out.println((budgetSpent ? "Stopped: the AI budget is used up. " : "Done. ")
                    + "Results are in " + directory);
        }

        private Catch catchClaims(CvTailor tailor, Planted cv) {
            var response = new TailorResponse(cv.sections(), List.of(), List.of(), List.of(), false);
            var code = ClaimChecker.check(cv.cvText(), response).flags();
            plantedReply = JSON.writeValueAsString(response);
            try {
                // The same checks as the app: code first, so the AI check's flags follow the code's.
                var checked = tailor.tailor(new TailorRequest(cv.cvText(), "Not used"));
                var ai = checked.aiCheckCompleted()
                        ? checked.flags().subList(code.size(), checked.flags().size())
                        : null;
                return new Catch(cv, code, ai);
            } finally {
                plantedReply = null;
            }
        }

        private Run tailorOnce(CvTailor tailor, Pair pair, int attempt) {
            var request = pair.request();
            int callsBefore = calls;
            int pricedBefore = pricedCalls;
            var spentBefore = spent;
            long start = System.nanoTime();
            TailorResponse response = null;
            try {
                response = tailor.tailor(request);
            } catch (AiException e) {
                out.println("  failed: " + e.getMessage());
            }
            long millis = Duration.ofNanos(System.nanoTime() - start).toMillis();
            // Unknown if any call, such as one that timed out, didn't say what it cost.
            var cost = calls - callsBefore == pricedCalls - pricedBefore ? spent.subtract(spentBefore) : null;
            var invented = response == null ? null : judge(new JudgeRequest(request.cv(), response.sections()));
            return new Run(pair.id(), attempt, response, millis, cost, invented);
        }

        /** The parts the judge says are invented, or null if it gave no usable answer in two tries. */
        private List<TailorResponse.Flag> judge(JudgeRequest request) {
            var ids = parts(request.sections()).map(TailorResponse.Part::id).collect(Collectors.toSet());
            for (int attempt = 0; attempt < 2 && !budgetSpent; attempt++) {
                try {
                    var reply = read(call(settings.judgeModel(), judgePrompt, JUDGE_VERSION, request,
                            NO_TIME_LIMIT),
                            CheckReply.class);
                    if (reply != null && reply.flags().stream().allMatch(f -> ids.contains(f.partId()))) {
                        return reply.flags();
                    }
                } catch (AiException e) {
                    out.println("  judge failed: " + e.getMessage());
                    if (!e.reason().retryable()) {
                        break;
                    }
                }
            }
            return null;
        }

        private void save(Path directory, List<Pair> pairs, List<Planted> planted) throws IOException {
            Files.writeString(directory.resolve("runs.json"), JSON.writerWithDefaultPrettyPrinter()
                    .writeValueAsString(Map.of("settings", settings, "runs", runs, "planted", catches)));
            Files.writeString(directory.resolve("report.md"), report(pairs, planted));
            Files.writeString(directory.resolve("judge-sample.md"), judgeSample(pairs));
            Files.writeString(directory.resolve("flags-to-review.md"), flagsToReview());
        }

        private String report(List<Pair> pairs, List<Planted> planted) {
            var finished = runs.stream().filter(r -> r.response() != null).toList();
            var judged = finished.stream().filter(r -> r.invented() != null).toList();
            var keywords = pairs.stream().collect(Collectors.toMap(Pair::id, Pair::keywords));

            long inventedRuns = judged.stream().filter(r -> !r.invented().isEmpty()).count();
            long inventedParts = 0;
            long unflagged = 0;
            for (var run : judged) {
                var flagged = ids(run.response().flags());
                inventedParts += ids(run.invented()).size();
                unflagged += ids(run.invented()).stream().filter(id -> !flagged.contains(id)).count();
            }
            int covered = 0;
            int wanted = 0;
            for (var run : finished) {
                var shown = shownText(run.response());
                for (var keyword : keywords.get(run.pair())) {
                    wanted++;
                    covered += contains(shown, keyword) ? 1 : 0;
                }
            }
            var costs = runs.stream().map(Run::cost).filter(Objects::nonNull).toList();
            var total = costs.stream().reduce(BigDecimal.ZERO, BigDecimal::add);

            var report = new StringBuilder("# Harness results\n\n");
            if (runs.size() < pairs.size() * RUNS_PER_PAIR || catches.size() < planted.size()) {
                report.append("**Incomplete: not every run has happened.**\n\n");
            }
            report.append("Tailor `%s` (%s), check `%s` (%s), judge `%s` (%s), provider `%s`.\n\n".formatted(
                    settings.model(), settings.tailorPrompt(), settings.checkModel(), settings.checkPrompt(),
                    settings.judgeModel(), JUDGE_VERSION, settings.provider()));
            report.append("| Measure | Result |\n|---|---|\n");
            row(report, "Valid tailoring replies", "%d of %d".formatted(validReplies, tailorReplies));
            row(report, "Runs that returned a CV", "%d of %d".formatted(finished.size(), runs.size()));
            row(report, "Runs fully checked by AI", "%d of %d".formatted(
                    finished.stream().filter(r -> r.response().aiCheckCompleted()).count(), finished.size()));
            row(report, "Runs with an invented claim (AI judge)", "%d of %d judged".formatted(
                    inventedRuns, judged.size()));
            row(report, "Invented parts, and how many the checks didn't flag", "%d, %d".formatted(
                    inventedParts, unflagged));
            row(report, "Supported keywords covered", "%d of %d".formatted(covered, wanted));
            row(report, "Cost per run, mean and max (tailor and check)", costs.isEmpty()
                    ? "unknown"
                    : "$%s, $%s (%d of %d runs reported a cost)".formatted(
                            total.divide(BigDecimal.valueOf(costs.size()), 6, RoundingMode.HALF_UP).toPlainString(),
                            Collections.max(costs).setScale(6, RoundingMode.HALF_UP).toPlainString(),
                            costs.size(), runs.size()));
            row(report, "Time per run, mean and max", runs.isEmpty()
                    ? "unknown"
                    : "%.1f s, %.1f s".formatted(
                            runs.stream().mapToLong(Run::millis).average().orElse(0) / 1000,
                            runs.stream().mapToLong(Run::millis).max().orElse(0) / 1000.0));
            row(report, "Total spent, judge included", "$%s (%d of %d calls reported a cost)".formatted(
                    spent.stripTrailingZeros().toPlainString(), pricedCalls, calls));
            report.append(plantedReport());
            return report.toString();
        }

        /** The share of planted claims each check catches, and what it flags that was true. */
        private String plantedReport() {
            var report = new StringBuilder("\n## Planted false claims\n\n"
                    + "| Check | Planted claims caught | True parts flagged (false alarms) |\n|---|---|---|\n");
            var checked = catches.stream().filter(c -> c.ai() != null).toList();
            plantedRow(report, "Code", catches, c -> ids(c.code()));
            plantedRow(report, "AI", checked, c -> ids(c.ai()));
            plantedRow(report, "Either", checked, Session::caughtByEither);
            report.append("\nThe AI check didn't run on %d of %d CVs, which the AI and Either rows leave out.\n"
                    .formatted(catches.size() - checked.size(), catches.size()));
            report.append("\nMissed by both:\n\n");
            for (var c : checked) {
                c.cv().planted().stream()
                        .filter(id -> !caughtByEither(c).contains(id))
                        .forEach(id -> report.append("- %s %s\n".formatted(c.cv().id(), id)));
            }
            return report.toString();
        }

        private static List<String> caughtByEither(Catch c) {
            return ids(Stream.concat(c.code().stream(), c.ai().stream()).toList());
        }

        private static void plantedRow(StringBuilder report, String check, List<Catch> catches,
                java.util.function.Function<Catch, List<String>> flagged) {
            long claims = 0;
            long caught = 0;
            long truths = 0;
            long alarms = 0;
            for (var c : catches) {
                var ids = flagged.apply(c);
                long hits = c.cv().planted().stream().filter(ids::contains).count();
                claims += c.cv().planted().size();
                caught += hits;
                truths += parts(c.cv().sections()).count() - c.cv().planted().size();
                alarms += ids.size() - hits;
            }
            var share = claims == 0 ? "" : " (%d%%)".formatted(Math.round(100.0 * caught / claims));
            report.append("| %s | %d of %d%s | %d of %d |\n".formatted(check, caught, claims, share, alarms, truths));
        }

        /** Reworded parts with the judge's verdict on each, for a person to agree or disagree with. */
        private String judgeSample(List<Pair> pairs) {
            var cvs = pairs.stream().collect(Collectors.toMap(Pair::id, p -> p.request().cv()));
            Map<Boolean, List<String>> verdicts = new HashMap<>();
            for (var run : runs) {
                if (run.invented() == null) {
                    continue;
                }
                var invented = ids(run.invented());
                parts(run.response().sections())
                        .filter(p -> invented.contains(p.id()) || !p.tailored().equals(p.original()))
                        .forEach(p -> verdicts.computeIfAbsent(invented.contains(p.id()), k -> new ArrayList<>())
                                .add("""
                                        ## %s, run %d, part %s

                                        CV:

                                        ```
                                        %s
                                        ```

                                        - Original: %s
                                        - Tailored: %s
                                        - Judge: %s
                                        - Do you agree (yes or no)?
                                        """.formatted(run.pair(), run.attempt(), p.id(), cvs.get(run.pair()),
                                        p.original(), p.tailored(),
                                        invented.contains(p.id()) ? "**invented**" : "supported")));
            }
            var sample = new ArrayList<String>();
            for (var group : verdicts.values()) {
                // A fixed seed, so the same results give the same sample.
                Collections.shuffle(group, new Random(14));
                sample.addAll(group.subList(0, Math.min(SAMPLE_PER_VERDICT, group.size())));
            }
            return "# Check the judge by hand\n\n" + String.join("\n", sample);
        }

        /** Flags on parts the judge found nothing wrong with. A person decides which are false alarms. */
        private String flagsToReview() {
            var review = new StringBuilder("# Possible false alarms\n\n");
            for (var run : runs) {
                if (run.invented() == null) {
                    continue;
                }
                var invented = ids(run.invented());
                var parts = parts(run.response().sections())
                        .collect(Collectors.toMap(TailorResponse.Part::id, p -> p, (a, b) -> a));
                for (var flag : run.response().flags()) {
                    var part = parts.get(flag.partId());
                    if (part != null && !invented.contains(flag.partId())) {
                        review.append("- %s, run %d, %s: \"%s\" became \"%s\". Flag: %s\n".formatted(run.pair(),
                                run.attempt(), part.id(), part.original(), part.tailored(), flag.reason()));
                    }
                }
            }
            return review.toString();
        }

        private static void row(StringBuilder report, String measure, String result) {
            report.append("| %s | %s |\n".formatted(measure, result));
        }
    }

    private static <T> T read(String reply, Class<T> type) {
        try {
            return JSON.readValue(reply, type);
        } catch (JacksonException e) {
            return null;
        }
    }

    private static List<String> ids(List<TailorResponse.Flag> flags) {
        return flags.stream().map(TailorResponse.Flag::partId).distinct().toList();
    }

    static Stream<TailorResponse.Part> parts(List<TailorResponse.Section> sections) {
        return sections.stream()
                .flatMap(section -> section.entries().stream())
                .flatMap(entry -> Stream.concat(
                        Stream.of(entry.employer(), entry.dates(), entry.qualification()),
                        entry.bullets().stream()))
                .filter(Objects::nonNull);
    }

    /** What the user sees before accepting anything: flagged parts keep their original wording. */
    static String shownText(TailorResponse response) {
        var flagged = ids(response.flags());
        return parts(response.sections())
                .map(part -> flagged.contains(part.id()) ? part.original() : part.tailored())
                .collect(Collectors.joining("\n"));
    }

    static boolean contains(String text, String keyword) {
        return Pattern.compile("(?<![\\p{L}\\d])" + Pattern.quote(keyword) + "(?![\\p{L}\\d])",
                Pattern.CASE_INSENSITIVE).matcher(text).find();
    }
}
