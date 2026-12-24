package dev.connell.curriculo;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import tools.jackson.databind.json.JsonMapper;

class RecordingsTest {

    private static final TailorRequest REQUEST = new TailorRequest("Sam Example", "Java developer");

    @TempDir
    private Path directory;

    @Test
    void aReplyIsFoundOnlyByTheSameModelPromptAndInput() {
        var recordings = new Recordings(new JsonMapper(), directory);

        recordings.save("example/model", "tailor-v1", REQUEST, "saved");

        assertThat(recordings.find("example/model", "tailor-v1", REQUEST)).contains("saved");
        assertThat(recordings.find("example/other", "tailor-v1", REQUEST)).isEmpty();
        assertThat(recordings.find("example/model", "tailor-v2", REQUEST)).isEmpty();
        assertThat(recordings.find("example/model", "tailor-v1",
                new TailorRequest("Alex Example", "Java developer"))).isEmpty();
        assertThat(recordings.find("example/model", "tailor-v1",
                new TailorRequest("Sam Example", "Go developer"))).isEmpty();
    }
}
