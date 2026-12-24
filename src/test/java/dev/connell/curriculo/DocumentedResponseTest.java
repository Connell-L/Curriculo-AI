package dev.connell.curriculo;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Fails if the example response in docs/architecture.md no longer matches the code. */
@SpringBootTest
@AutoConfigureMockMvc
class DocumentedResponseTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @MockitoBean
    private CvTailor tailor;

    @Test
    void apiReturnsTheDocumentedFormat() throws Exception {
        var docs = Files.readString(Path.of("docs/architecture.md"));
        var blocks = Pattern.compile("```json\n(.*?)```", Pattern.DOTALL).matcher(docs);
        var example = blocks.results()
                .map(match -> match.group(1))
                .filter(block -> block.contains("\"sections\""))
                .findFirst()
                .orElseThrow();
        var response = json.readValue(example, TailorResponse.class);
        // Reading a response skips leftOut, as an AI reply is read the same way, so it is read separately.
        var leftOut = json.readTree(example).get("leftOut").valueStream().map(JsonNode::asString).toList();
        when(tailor.tailor(any())).thenReturn(new TailorResponse(response.sections(), response.matched(),
                response.gaps(), response.flags(), response.aiCheckCompleted(), leftOut));

        mvc.perform(post("/api/tailor")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"cv\": \"Sam Example\", \"advert\": \"Java developer\"}"))
                .andExpect(content().json(example, JsonCompareMode.STRICT));
    }
}
