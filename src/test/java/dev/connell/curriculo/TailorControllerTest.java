package dev.connell.curriculo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import tools.jackson.databind.json.JsonMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class TailorControllerTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JsonMapper json;

    @Test
    void returnsEachCvLineAsAPartWithItsOwnId() throws Exception {
        tailor("Sam Example\n\n  Helped maintain Java services  \n", "Java developer")
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {
                          "sections": [{"heading": "CV", "entries": [{
                            "employer": null, "dates": null, "qualification": null,
                            "bullets": [
                              {"id": "p1", "original": "Sam Example", "tailored": "Sam Example"},
                              {"id": "p2", "original": "Helped maintain Java services",
                               "tailored": "Helped maintain Java services"}
                            ]
                          }]}],
                          "matched": [], "gaps": [], "flags": [], "aiCheckCompleted": true, "leftOut": []
                        }
                        """, JsonCompareMode.STRICT));
    }

    @ParameterizedTest
    @CsvSource({"12000, 8000, 200", "12001, 8000, 400", "12000, 8001, 400"})
    void limitsInputLength(int cvLength, int advertLength, int expectedStatus) throws Exception {
        tailor("a".repeat(cvLength), "b".repeat(advertLength))
                .andExpect(status().is(expectedStatus));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "",
            "not json",
            "{}",
            "{\"cv\": \"\", \"advert\": \"Java developer\"}",
            "{\"cv\": \"Sam Example\", \"advert\": \"  \\n \"}",
            "{\"cv\": null, \"advert\": \"Java developer\"}",
            "{\"cv\": \"Sam Example\"}"
    })
    void rejectsMissingOrEmptyInput(String body) throws Exception {
        mvc.perform(post("/api/tailor").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isBadRequest());
    }

    @Test
    void saysWhatWasWrongWithoutLoggingTheCv(CapturedOutput output) throws Exception {
        tailor("Sam Example ".repeat(1001), "Java developer")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("cv must be at most 12000 characters"));

        assertThat(output).doesNotContain("Sam Example");
    }

    private ResultActions tailor(String cv, String advert) throws Exception {
        return mvc.perform(post("/api/tailor")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("cv", cv, "advert", advert))));
    }
}
