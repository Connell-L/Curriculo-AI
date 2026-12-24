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

        assertThatThrownBy(() -> app.run("--ai.mode=record"))
                .hasStackTraceContaining(AiClient.class.getName());
    }

    @Test
    void wontStartLiveWithoutAKey() {
        var app = new SpringApplicationBuilder(CurriculoApplication.class).web(WebApplicationType.NONE);

        // The blank argument also hides any real key in the environment.
        assertThatThrownBy(() -> app.run("--ai.mode=live", "--openrouter.api.key="))
                .hasStackTraceContaining("needs the OPENROUTER_API_KEY environment variable");
    }
}
