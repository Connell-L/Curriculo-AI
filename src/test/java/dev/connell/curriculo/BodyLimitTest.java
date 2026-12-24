package dev.connell.curriculo;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublisher;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;

import tools.jackson.databind.json.JsonMapper;

/** Over real HTTP, as MockMvc doesn't handle request bodies as the server does. All text here is made up. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "allowed.origin=https://site.example")
@ExtendWith(OutputCaptureExtension.class)
class BodyLimitTest {

    private static final String SITE = "https://site.example";
    private static final String BODY = "{\"cv\": \"Wrote unit tests\", \"advert\": \"Java developer\"}";
    private static final JsonMapper JSON = new JsonMapper();
    private final HttpClient client = HttpClient.newHttpClient();

    @LocalServerPort
    private int port;

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void acceptsABodyAtTheLimit(boolean chunked) throws Exception {
        var response = post(padded(BodyLimitFilter.MAX_BYTES), chunked, SITE);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("Wrote unit tests");
    }

    @ParameterizedTest
    @CsvSource({"200001, false", "200001, true", "1000000, false", "1000000, true"})
    void refusesABiggerOneWithoutReturningOrLoggingIt(int bytes, boolean chunked, CapturedOutput output)
            throws Exception {
        var response = post(padded(bytes), chunked, SITE);

        assertThat(response.statusCode()).isEqualTo(413);
        assertThat(response.headers().firstValue("Content-Type")).hasValue("application/problem+json");
        assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).hasValue(SITE);
        assertThat(JSON.readValue(response.body(), Map.class))
                .containsEntry("status", 413)
                .containsEntry("detail", "The request is too large");
        assertThat(response.body()).doesNotContain("Wrote unit tests");
        assertThat(output).doesNotContain("Wrote unit tests");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void givesOtherOriginsNeitherThe413NorCorsHeaders(boolean chunked) throws Exception {
        var response = post(padded(300_000), chunked, "https://other.example");

        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.headers().firstValue("Access-Control-Allow-Origin")).isEmpty();
    }

    // Only the headers are sent, so an answer shows that the server didn't wait to read the body.
    @Test
    void refusesAStatedLengthBeforeTheBodyArrives() throws IOException {
        try (var socket = new Socket("localhost", port)) {
            socket.setSoTimeout(10_000);
            socket.getOutputStream().write(("""
                    POST /api/tailor HTTP/1.1\r
                    Host: localhost\r
                    Content-Type: application/json\r
                    Content-Length: 1000000000\r
                    \r
                    """).getBytes(StandardCharsets.US_ASCII));

            var status = new String(socket.getInputStream().readNBytes(12), StandardCharsets.US_ASCII);

            assertThat(status).isEqualTo("HTTP/1.1 413");
        }
    }

    // Spring reads a form sent with PUT into memory before it looks for a handler.
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void limitsBodiesThatAreNotJson(boolean chunked) throws Exception {
        var form = ("cv=" + "a".repeat(300_000)).getBytes(StandardCharsets.UTF_8);
        var request = request("application/x-www-form-urlencoded").PUT(publisher(form, chunked)).build();

        assertThat(client.send(request, BodyHandlers.ofString()).statusCode()).isEqualTo(413);
    }

    // As before the limit, rather than an error from reading the body twice.
    @ParameterizedTest
    @ValueSource(strings = {"multipart/form-data; boundary=x", "application/x-www-form-urlencoded", "text/plain"})
    void stillSaysThatOnlyJsonIsAccepted(String type) throws Exception {
        var body = "--x\r\nContent-Disposition: form-data; name=\"cv\"\r\n\r\nWrote unit tests\r\n--x--\r\n";
        for (var chunked : new boolean[] {false, true}) {
            var request = request(type).POST(publisher(body.getBytes(StandardCharsets.UTF_8), chunked)).build();

            assertThat(client.send(request, BodyHandlers.ofString()).statusCode()).isEqualTo(415);
        }
    }

    // Each is written over and over until the CV and advert are as long as they may be.
    @ParameterizedTest
    @ValueSource(strings = {"Café Zoë Łódź ", "😀", "漢", "\"Quoted\" \\ back\tslash\n", "a\u0001"})
    void acceptsTheLongestCvAndAdvert(String text) throws Exception {
        var cv = repeatTo(text, TailorController.MAX_CV_LENGTH);
        var advert = repeatTo(text, TailorController.MAX_ADVERT_LENGTH);
        var plain = JSON.writeValueAsString(new TailorRequest(cv, advert));
        // Some clients escape every character, which is the longest way to write it.
        var escaped = "{\"cv\": \"" + escape(cv) + "\", \"advert\": \"" + escape(advert) + "\"}";

        for (var body : new String[] {plain, escaped}) {
            for (var chunked : new boolean[] {false, true}) {
                var response = post(body.getBytes(StandardCharsets.UTF_8), chunked, SITE);

                assertThat(response.statusCode()).isEqualTo(200);
            }
        }
    }

    private static String repeatTo(String text, int length) {
        var repeated = text.repeat(length / text.length());
        return repeated + "a".repeat(length - repeated.length());
    }

    private static String escape(String text) {
        return text.chars().mapToObj("\\u%04x"::formatted).collect(Collectors.joining());
    }

    // JSON allows any amount of space after the value.
    private static byte[] padded(int bytes) {
        return (BODY + " ".repeat(bytes - BODY.length())).getBytes(StandardCharsets.UTF_8);
    }

    private static BodyPublisher publisher(byte[] body, boolean chunked) {
        // A stream's length isn't known in advance, so the client sends it in chunks.
        return chunked
                ? BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(body))
                : BodyPublishers.ofByteArray(body);
    }

    private HttpRequest.Builder request(String contentType) {
        return HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/tailor"))
                .header("Content-Type", contentType);
    }

    private HttpResponse<String> post(byte[] body, boolean chunked, String origin) throws Exception {
        var request = request("application/json").header("Origin", origin).POST(publisher(body, chunked)).build();
        return client.send(request, BodyHandlers.ofString());
    }
}
