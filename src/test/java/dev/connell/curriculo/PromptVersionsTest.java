package dev.connell.curriculo;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Stops a prompt that has been recorded or compared from changing, which would make old recordings and
 * harness results misleading.
 *
 * <p>Pin a prompt once it has been recorded or compared, by adding it to {@code PINNED}. Until then it may
 * still be edited. A recording in {@code recordings} is caught below, but a harness comparison leaves
 * nothing in the repository, so pin those by hand. The hash is the SHA-256 of the file with Unix line
 * endings: {@code tr -d '\r' < file | sha256sum}. Never change or remove an entry.
 */
class PromptVersionsTest {

    private static final Map<String, String> PINNED = Map.of(
            "tailor-v1", "4d90610bd9cff4c1909751de14641249a0ade006e40f2f63f69c57554797455e",
            "check-v1", "f9c4ef4ed4db9533e6c87ef4e346ba48132b6713737bc3698ac2f23ea9d4e5bb",
            "judge-v1", "195705c5d9ea3cb088db34802e1185986b43a4b73be56e3ee12f1413e29e973e");

    static Iterable<String> pinned() {
        return PINNED.keySet();
    }

    @ParameterizedTest
    @MethodSource("pinned")
    void aPinnedPromptIsUnchanged(String version) throws IOException, NoSuchAlgorithmException {
        // The source file, as a deleted one can linger in target/ until the next clean build.
        var file = Path.of(version.startsWith("judge-") ? "src/test/resources/harness" : "src/main/resources/prompts",
                version + ".txt");
        var advice = "%s has been recorded or compared, so it must not change or be deleted. "
                .formatted(file) + "Put it back, and add a new version in a new file instead.";
        assertThat(file).as(advice).exists();

        // Git may check the file out with Windows line endings.
        var text = Files.readString(file).replace("\r\n", "\n");
        var hash = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)));

        assertThat(hash).as(advice).isEqualTo(PINNED.get(version));
    }

    // Not src/test/resources/recordings: those are written by hand, and need fixtures for the current
    // versions before a new prompt has been tried.
    @Test
    void everyRecordedPromptIsPinned() throws IOException {
        try (var files = Files.list(Path.of("recordings"))) {
            // By file name, so that no recording is read into a failure message.
            var versions = files.map(file -> file.getFileName().toString())
                    .filter(name -> name.endsWith(".json"))
                    .map(name -> name.replaceFirst("-[0-9a-f]{64}\\.json$", ""));

            assertThat(versions)
                    .as("A recording in recordings/ uses a prompt version that isn't pinned. Add it to PINNED")
                    .isSubsetOf(PINNED.keySet());
        }
    }
}
