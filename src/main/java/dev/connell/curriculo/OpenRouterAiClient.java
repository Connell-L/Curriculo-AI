package dev.connell.curriculo;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Calls OpenRouter's chat completions API, which costs money. It logs tokens, time and cost only:
 * never the request or the reply, which contain the CV. Record mode also saves each reply for replay.
 */
@Component
@ConditionalOnExpression("'${ai.mode}'.equalsIgnoreCase('live') or '${ai.mode}'.equalsIgnoreCase('record')")
class OpenRouterAiClient implements AiClient {

    static final String PROMPT_VERSION = "tailor-v1";
    static final String PROMPT = "prompts/" + PROMPT_VERSION + ".txt";
    static final String CHECK_PROMPT_VERSION = "check-v1";
    static final String CHECK_PROMPT = "prompts/" + CHECK_PROMPT_VERSION + ".txt";

    /** For an error inside a 200 response that gives no code, which is treated as a provider failure. */
    private static final int NO_CODE = 0;

    private static final Logger log = LoggerFactory.getLogger(OpenRouterAiClient.class);

    private final HttpClient http = HttpClient.newHttpClient();
    private final JsonMapper json;
    private final URI url;
    private final String apiKey;
    private final String model;
    private final String checkModel;
    private final int maxOutputTokens;
    private final Duration timeout;
    private final String prompt;
    private final String checkPrompt;
    private final Recordings recordings;
    private final boolean record;

    // For the test harness only. The app routes to any qualifying provider.
    String provider = "";
    // Told about every call, failed ones included. The harness replaces what the app does with it.
    Consumer<RunDetails.Call> onUsage = usage -> {};

    OpenRouterAiClient(JsonMapper json,
            @Value("${openrouter.url}") URI url,
            @Value("${openrouter.api.key:}") String apiKey,
            @Value("${ai.model}") String model,
            @Value("${ai.check-model}") String checkModel,
            @Value("${ai.max-output-tokens}") int maxOutputTokens,
            @Value("${ai.timeout}") Duration timeout,
            @Value("${ai.mode}") String mode,
            Recordings recordings) throws IOException {
        if (apiKey.isBlank()) {
            throw new IllegalStateException("AI_MODE=" + mode + " needs the OPENROUTER_API_KEY environment variable");
        }
        this.json = json;
        this.url = url;
        this.apiKey = apiKey.strip();
        this.model = model;
        this.checkModel = checkModel;
        this.maxOutputTokens = maxOutputTokens;
        this.timeout = timeout;
        this.prompt = new ClassPathResource(PROMPT).getContentAsString(StandardCharsets.UTF_8);
        this.checkPrompt = new ClassPathResource(CHECK_PROMPT).getContentAsString(StandardCharsets.UTF_8);
        this.recordings = recordings;
        this.record = mode.equalsIgnoreCase("record");
    }

    /** Each call's cost counts towards the daily budget. */
    @Autowired
    void countCosts(Limits limits, RunDetails runDetails) {
        onUsage = usage -> {
            limits.spend(usage.costUsd());
            runDetails.add(usage);
        };
    }

    @Override
    public String tailor(TailorRequest request, Duration timeLeft) {
        return call(model, prompt, PROMPT_VERSION, request, timeLeft);
    }

    @Override
    public String check(CheckRequest request, Duration timeLeft) {
        return call(checkModel, checkPrompt, CHECK_PROMPT_VERSION, request, timeLeft);
    }

    /**
     * Sends one request with the given prompt, and waits for the shorter of the timeout and the time left.
     * The harness uses it for its judge and to compare prompts.
     */
    String call(String model, String prompt, String promptVersion, Object request, Duration timeLeft) {
        var wait = timeLeft.compareTo(timeout) < 0 ? timeLeft : timeout;
        long start = System.nanoTime();
        HttpResponse<String> response;
        try {
            response = send(model, body(model, prompt, request), wait, start);
        } catch (AiException e) {
            // No answer, so what it used isn't known.
            onUsage.accept(new RunDetails.Call(promptVersion, model, null, null, null, millisSince(start)));
            throw e;
        }
        var body = parse(response.body());
        var usage = body.path("usage");
        var used = new RunDetails.Call(promptVersion, model, wholeNumber(usage.path("prompt_tokens")),
                wholeNumber(usage.path("completion_tokens")), decimal(usage.path("cost")), millisSince(start));
        // "?" means the response didn't say.
        log.info("AI call: prompt={} model={} status={} input_tokens={} output_tokens={} cost_usd={} time_ms={}",
                promptVersion, model, response.statusCode(), orUnknown(used.inputTokens()),
                orUnknown(used.outputTokens()), used.costUsd() == null ? "?" : used.costUsd().toPlainString(),
                used.timeMs());
        onUsage.accept(used);

        if (response.statusCode() != 200) {
            throw error(response.statusCode(), body.path("error"));
        }
        var choice = body.path("choices").path(0);
        // OpenRouter can also report a failure inside a 200 response, for the request or for one choice.
        var failure = body.path("error").isObject() ? body.path("error") : choice.path("error");
        if (failure.isObject()) {
            throw error(failure.path("code").asInt(NO_CODE), failure);
        }
        // Checked first, as a cut-off reply is empty or half a JSON document.
        if (choice.path("finish_reason").asString("").equals("length")) {
            log.warn("AI reply cut off at the token limit: prompt={} model={} max_output_tokens={}",
                    promptVersion, model, maxOutputTokens);
            throw new AiException(AiException.Reason.CUT_OFF);
        }
        var content = choice.path("message").path("content").asString("");
        if (content.isBlank()) {
            throw providerError();
        }
        var reply = withoutCodeFence(content);
        if (record) {
            recordings.save(model, promptVersion, request, reply);
        }
        return reply;
    }

    /** The user's text goes in as JSON strings, so it can't pass for part of the prompt. */
    private String body(String model, String prompt, Object request) {
        return json.writeValueAsString(Map.of(
                "model", model,
                "messages", List.of(
                        Map.of("role", "system", "content", prompt),
                        Map.of("role", "user", "content", json.writeValueAsString(request))),
                "max_completion_tokens", maxOutputTokens,
                "reasoning", Map.of("effort", "low"),
                "provider", routing()));
    }

    /** Only providers that don't train on or keep the data. */
    private Map<String, Object> routing() {
        var routing = new LinkedHashMap<String, Object>(Map.of("data_collection", "deny", "zdr", true));
        if (!provider.isBlank()) {
            routing.put("only", List.of(provider));
        }
        return routing;
    }

    private HttpResponse<String> send(String model, String body, Duration wait, long start) {
        var request = HttpRequest.newBuilder(url)
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        // HttpRequest's own timeout stops at the response headers, so this one covers the body too.
        var response = http.sendAsync(request, HttpResponse.BodyHandlers.ofString());
        try {
            return response.get(wait.toNanos(), TimeUnit.NANOSECONDS);
        } catch (TimeoutException | ExecutionException e) {
            response.cancel(true);
            var failure = e instanceof ExecutionException ? e.getCause() : e;
            log.warn("AI call failed: model={} error={} time_ms={}",
                    model, failure.getClass().getSimpleName(), millisSince(start));
            throw providerError();
        } catch (InterruptedException e) {
            response.cancel(true);
            Thread.currentThread().interrupt();
            throw providerError();
        }
    }

    private JsonNode parse(String body) {
        try {
            return json.readTree(body);
        } catch (JacksonException e) {
            // Not logged: the message can quote the reply.
            return json.missingNode();
        }
    }

    /**
     * The status is the response's, or the code of an error inside a 200 response. 402 is out of credit.
     * 403 is a spent budget, but can mean other things too. 408 is a timeout. Any other status below 500,
     * 429 included, would most likely fail again if retried at once.
     */
    private static AiException error(int status, JsonNode error) {
        var message = error.path("message").asString("").toLowerCase();
        if (status == 402 || status == 403 && (message.contains("limit") || message.contains("budget"))) {
            return new AiException(AiException.Reason.BUDGET_SPENT);
        }
        if (status == NO_CODE || status == 408 || status >= 500) {
            return providerError();
        }
        return new AiException(AiException.Reason.REJECTED);
    }

    private static AiException providerError() {
        return new AiException(AiException.Reason.UNAVAILABLE);
    }

    /** Models sometimes wrap JSON in a Markdown code block, despite being asked not to. */
    private static String withoutCodeFence(String content) {
        return content.strip().replaceAll("^```(?:json)?\\s*|\\s*```$", "");
    }

    private static BigDecimal decimal(JsonNode node) {
        return node.isNumber() ? node.decimalValue() : null;
    }

    private static Long wholeNumber(JsonNode node) {
        return node.isNumber() ? node.decimalValue().longValue() : null;
    }

    private static Object orUnknown(Object value) {
        return value == null ? "?" : value;
    }

    private static long millisSince(long start) {
        return Duration.ofNanos(System.nanoTime() - start).toMillis();
    }
}
