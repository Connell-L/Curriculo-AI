package dev.connell.curriculo;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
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
                .andExpect(jsonPath("$.gaps[0]").value("Kubernetes"))
                .andExpect(jsonPath("$.flags[0].partId").value("p2"))
                .andExpect(jsonPath("$.aiCheckCompleted").value(true));
    }

    @Test
    void saysSoWhenThereIsNoSavedResponse() throws Exception {
        tailor("Go developer")
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.detail").value("No saved response for this CV, advert, model and prompt. "
                        + "Send the same request with AI_MODE=record first."));
    }

    private ResultActions tailor(String advert) throws Exception {
        return mvc.perform(post("/api/tailor")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"cv": "Sam Example\\nHelped maintain Java services", "advert": "%s"}
                        """.formatted(advert)));
    }
}
