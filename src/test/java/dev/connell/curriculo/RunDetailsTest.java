package dev.connell.curriculo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import tools.jackson.databind.json.JsonMapper;

class RunDetailsTest {

    @SpringBootTest
    @AutoConfigureMockMvc
    @Nested
    class ByDefault {

        @Autowired
        private MockMvc mvc;

        @Test
        void sendsNothing() throws Exception {
            mvc.perform(request()).andExpect(status().isOk()).andExpect(header().doesNotExist(RunDetails.HEADER));
        }
    }

    @SpringBootTest(properties = {"ai.run-details=true", "ai.fake.scenario=check-failed"})
    @AutoConfigureMockMvc
    @Nested
    class On {

        @Autowired
        private MockMvc mvc;

        @Test
        void listsBothCallsAndTheRetryForEachRunOnItsOwn() throws Exception {
            for (int run = 0; run < 2; run++) {
                var response = mvc.perform(request()).andExpect(status().isOk()).andReturn().getResponse();

                assertThat(prompts(response.getHeader(RunDetails.HEADER))).containsExactly("tailor", "check", "check");
            }
        }

        @Test
        void isNotReadableByAPageOnAnotherOrigin() throws Exception {
            mvc.perform(request().header(HttpHeaders.ORIGIN, "https://connell-l.github.io"))
                    .andExpect(status().isOk())
                    .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS));
        }
    }

    @SpringBootTest(properties = {"ai.run-details=true", "ai.fake.scenario=invalid-json"})
    @AutoConfigureMockMvc
    @Nested
    class FailedRun {

        @Autowired
        private MockMvc mvc;

        @Test
        void isReportedToo() throws Exception {
            var response = mvc.perform(request()).andExpect(status().isBadGateway()).andReturn().getResponse();

            assertThat(prompts(response.getHeader(RunDetails.HEADER))).containsExactly("tailor", "tailor");
        }
    }

    private static MockHttpServletRequestBuilder request() {
        return post("/api/tailor")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"cv\": \"Helped maintain Java services\", \"advert\": \"Java developer\"}");
    }

    private static List<String> prompts(String header) {
        return new JsonMapper().readTree(header).path("calls").valueStream()
                .map(call -> call.path("prompt").asString())
                .toList();
    }
}
