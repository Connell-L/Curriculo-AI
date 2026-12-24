package dev.connell.curriculo;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import tools.jackson.databind.json.JsonMapper;

/**
 * Saved replies, one file for each model, prompt version, CV and advert. The files hold the CV and
 * advert and are committed to a public repository, so only made-up ones may be recorded.
 */
@Component
class Recordings {

    private static final Logger log = LoggerFactory.getLogger(Recordings.class);

    private final JsonMapper json;
    private final Path directory;

    Recordings(JsonMapper json, @Value("${ai.recordings-dir}") Path directory) {
        this.json = json;
        this.directory = directory;
    }

    Path file(String model, String promptVersion, TailorRequest request) {
        // A JSON array, so that no two sets of values join into the same text.
        var key = json.writeValueAsString(List.of(model, promptVersion, request.cv(), request.advert()));
        try {
            var hash = MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            return directory.resolve(promptVersion + "-" + HexFormat.of().formatHex(hash) + ".json");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    Optional<String> find(String model, String promptVersion, TailorRequest request) {
        var file = file(model, promptVersion, request);
        if (!Files.exists(file)) {
            log.warn("No saved response: model={} expected_file={}", model, file);
            return Optional.empty();
        }
        return Optional.of(json.readTree(file).path("reply").asString(""));
    }

    /** Replaces any reply already saved for the same key. */
    void save(String model, String promptVersion, TailorRequest request, String reply) {
        var file = file(model, promptVersion, request);
        var recording = new LinkedHashMap<String, String>();
        recording.put("model", model);
        recording.put("promptVersion", promptVersion);
        recording.put("cv", request.cv());
        recording.put("advert", request.advert());
        recording.put("reply", reply);
        try {
            Files.createDirectories(directory);
            Files.writeString(file, json.writerWithDefaultPrettyPrinter().writeValueAsString(recording) + "\n");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        log.info("Saved response: model={} file={}", model, file);
    }
}
