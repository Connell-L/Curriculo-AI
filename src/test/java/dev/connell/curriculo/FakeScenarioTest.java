package dev.connell.curriculo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Duration;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

/** Each way fake mode can go wrong, as seen through the API. */
class FakeScenarioTest {

    @SpringBootTest(properties = {"ai.fake.scenario=slow", "ai.fake.delay=200ms"})
    @AutoConfigureMockMvc
    @Nested
    class Slow {

        @Autowired
        private MockMvc mvc;

        @Test
        void waitsBeforeReplying() throws Exception {
            long start = System.nanoTime();

            tailor(mvc).andExpect(status().isOk());

            assertThat(Duration.ofNanos(System.nanoTime() - start)).isGreaterThanOrEqualTo(Duration.ofMillis(200));
        }
    }

    @SpringBootTest(properties = {"ai.fake.scenario=slow", "ai.time-limit=200ms"})
    @AutoConfigureMockMvc
    @Nested
    class SlowerThanTheTimeLimit {

        @Autowired
        private MockMvc mvc;

        @Test
        void failsAsAProviderFailureDoes() throws Exception {
            tailor(mvc).andExpect(status().isBadGateway());
        }
    }

    @SpringBootTest(properties = "ai.fake.scenario=false-claim")
    @AutoConfigureMockMvc
    @Nested
    class FalseClaim {

        @Autowired
        private MockMvc mvc;

        @Test
        void changesAPartAndFlagsIt() throws Exception {
            tailor(mvc)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.sections[0].entries[0].bullets[0].original")
                            .value("Helped maintain Java services"))
                    .andExpect(jsonPath("$.sections[0].entries[0].bullets[0].tailored")
                            .value("Helped maintain Java services, leading a team of 5"))
                    .andExpect(jsonPath("$.flags[0].partId").value("p1"))
                    .andExpect(jsonPath("$.flags[0].claim").value("leading a team of 5"))
                    .andExpect(jsonPath("$.aiCheckCompleted").value(true));
        }
    }

    @SpringBootTest(properties = "ai.fake.scenario=check-failed")
    @AutoConfigureMockMvc
    @Nested
    class CheckFailed {

        @Autowired
        private MockMvc mvc;

        @Test
        void returnsTheCvMarkedAsNotFullyChecked() throws Exception {
            tailor(mvc)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.sections[0].entries[0].bullets[0].original")
                            .value("Helped maintain Java services"))
                    // Reworded, or there would be nothing to check.
                    .andExpect(jsonPath("$.sections[0].entries[0].bullets[0].tailored")
                            .value("Helped maintain Java services."))
                    .andExpect(jsonPath("$.aiCheckCompleted").value(false));
        }
    }

    @SpringBootTest(properties = "ai.fake.scenario=invalid-json")
    @AutoConfigureMockMvc
    @ExtendWith(OutputCaptureExtension.class)
    @Nested
    class InvalidJson {

        @Autowired
        private MockMvc mvc;

        @Test
        void returns502WithoutLoggingTheCv(CapturedOutput output) throws Exception {
            tailor(mvc)
                    .andExpect(status().isBadGateway())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(content().json("""
                            {"title": "Bad Gateway", "status": 502,
                             "detail": "The AI returned an invalid response"}
                            """, JsonCompareMode.STRICT));

            assertThat(output).doesNotContain("Helped maintain");
        }
    }

    @SpringBootTest(properties = "ai.fake.scenario=provider-error")
    @AutoConfigureMockMvc
    @Nested
    class ProviderError {

        @Autowired
        private MockMvc mvc;

        @Test
        void returns502() throws Exception {
            tailor(mvc)
                    .andExpect(status().isBadGateway())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(content().json("""
                            {"title": "Bad Gateway", "status": 502,
                             "detail": "The AI provider returned an error"}
                            """, JsonCompareMode.STRICT));
        }
    }

    @SpringBootTest(properties = "ai.fake.scenario=budget-spent")
    @AutoConfigureMockMvc
    @Nested
    class BudgetSpent {

        @Autowired
        private MockMvc mvc;

        @Test
        void returns503() throws Exception {
            tailor(mvc)
                    .andExpect(status().isServiceUnavailable())
                    .andExpect(content().contentType(MediaType.APPLICATION_PROBLEM_JSON))
                    .andExpect(content().json("""
                            {"title": "Service Unavailable", "status": 503,
                             "detail": "The AI budget is used up"}
                            """, JsonCompareMode.STRICT));
        }
    }

    private static ResultActions tailor(MockMvc mvc) throws Exception {
        return mvc.perform(post("/api/tailor")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"cv\": \"Helped maintain Java services\", \"advert\": \"Java developer\"}"));
    }
}
