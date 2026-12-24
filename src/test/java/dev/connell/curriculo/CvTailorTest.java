package dev.connell.curriculo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.json.JsonMapper;

class CvTailorTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "Sorry, I can't help with that",
            "null",
            "{}",
            "{\"sections\": [null], \"matched\": [], \"gaps\": [], \"flags\": [], \"aiCheckCompleted\": false}",
            """
            {"sections": [{"heading": "CV", "entries": [{"bullets": [{"id": "p1", "original": "Sam"}]}]}],
             "matched": [], "gaps": [], "flags": [], "aiCheckCompleted": false}
            """
    })
    void rejectsAReplyThatIsNotACompleteCv(String reply) {
        var tailor = new CvTailor(request -> reply, new JsonMapper());

        assertThatThrownBy(() -> tailor.tailor(new TailorRequest("Sam Example", "Java developer")))
                .isInstanceOfSatisfying(ResponseStatusException.class,
                        e -> assertThat(e.getStatusCode())
                                .isEqualTo(HttpStatus.BAD_GATEWAY));
    }
}
