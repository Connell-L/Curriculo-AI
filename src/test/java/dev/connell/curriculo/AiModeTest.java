package dev.connell.curriculo;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;

class AiModeTest {

    /** A mode that isn't built yet must not quietly fall back to fake replies. */
    @Test
    void wontStartInAnUnsupportedMode() {
        var app = new SpringApplicationBuilder(CurriculoApplication.class).web(WebApplicationType.NONE);

        assertThatThrownBy(() -> app.run("--ai.mode=live"))
                .hasStackTraceContaining(AiClient.class.getName());
    }
}
