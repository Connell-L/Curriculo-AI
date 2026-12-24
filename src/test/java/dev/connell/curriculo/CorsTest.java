package dev.connell.curriculo;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest(properties = "allowed.origin=https://site.example")
@AutoConfigureMockMvc
class CorsTest {

    private static final String BODY = "{\"cv\": \"Wrote unit tests\", \"advert\": \"Java developer\"}";

    @Autowired
    private MockMvc mvc;

    @Test
    void acceptsTheSitesOwnOrigin() throws Exception {
        mvc.perform(options("/api/tailor")
                        .header("Origin", "https://site.example")
                        .header("Access-Control-Request-Method", "POST")
                        .header("Access-Control-Request-Headers", "content-type"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "https://site.example"));
        mvc.perform(post("/api/tailor")
                        .header("Origin", "https://site.example")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "https://site.example"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://other.example", "http://site.example", "null"})
    void rejectsOtherOrigins(String origin) throws Exception {
        mvc.perform(options("/api/tailor")
                        .header("Origin", origin)
                        .header("Access-Control-Request-Method", "POST"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/tailor")
                        .header("Origin", origin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(BODY))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/health").header("Origin", origin))
                .andExpect(status().isForbidden());
    }

    // Such as the host's health check.
    @Test
    void acceptsRequestsWithNoOrigin() throws Exception {
        mvc.perform(get("/api/health")).andExpect(status().isOk());
    }
}
