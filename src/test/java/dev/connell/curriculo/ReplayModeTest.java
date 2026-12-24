package dev.connell.curriculo;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.stringContainsInOrder;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/**
 * The whole app in replay mode. The saved response it reads was written by hand: it is made up, not a
 * real recording, and "example/model" isn't a real model.
 */
@SpringBootTest(properties = {
        "ai.mode=replay",
        "ai.model=example/model",
        "ai.check-model=example/check-model",
        "ai.recordings-dir=src/test/resources/recordings",
        "ai.run-details=true",
})
@AutoConfigureMockMvc
class ReplayModeTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void returnsTheSavedResponse() throws Exception {
        tailor("Java developer with Kubernetes")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sections[0].entries[0].bullets[1].tailored")
                        .value("Helped to maintain Java services"))
                // The part named for Java is flagged by the check, so it isn't shown as matched.
                .andExpect(jsonPath("$.matched").isEmpty())
                .andExpect(jsonPath("$.gaps[0]").value("Kubernetes"))
                .andExpect(jsonPath("$.gaps[1]").value("Java"))
                .andExpect(jsonPath("$.flags[0].partId").value("p2"))
                .andExpect(jsonPath("$.aiCheckCompleted").value(true));
    }

    @Test
    void saysSoWhenThereIsNoSavedResponse() throws Exception {
        tailor("Go developer")
                .andExpect(status().isInternalServerError())
                .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(content().json("""
                        {"title": "Internal Server Error", "status": 500,
                         "detail": "No saved response for this CV, advert, model and prompt. \
                        Send the same request with AI_MODE=record first."}
                        """, JsonCompareMode.STRICT))
                // One call, so it wasn't retried.
                .andExpect(header().string(RunDetails.HEADER, stringContainsInOrder("\"prompt\":\"tailor-v2\"")))
                .andExpect(header().string(RunDetails.HEADER, not(stringContainsInOrder("tailor-v2", "tailor-v2"))));
    }

    private ResultActions tailor(String advert) throws Exception {
        return mvc.perform(post("/api/tailor")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"cv": "Sam Example\\nHelped maintain Java services", "advert": "%s"}
                        """.formatted(advert)));
    }
}
