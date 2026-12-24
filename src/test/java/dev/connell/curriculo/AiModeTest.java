package dev.connell.curriculo;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;

class AiModeTest {

    /** A misspelt mode must not quietly fall back to fake replies. */
    @Test
    void wontStartInAnUnsupportedMode() {
        var app = new SpringApplicationBuilder(CurriculoApplication.class).web(WebApplicationType.NONE);

        assertThatThrownBy(() -> app.run("--ai.mode=recrod"))
                .hasStackTraceContaining(AiClient.class.getName());
    }

    @ParameterizedTest
    @ValueSource(strings = {"live", "record"})
    void wontStartAPaidModeWithoutAKey(String mode) {
        var app = new SpringApplicationBuilder(CurriculoApplication.class).web(WebApplicationType.NONE);

        // The blank argument also hides any real key in the environment.
        assertThatThrownBy(() -> app.run("--ai.mode=" + mode, "--openrouter.api.key="))
                .hasStackTraceContaining("needs the OPENROUTER_API_KEY environment variable");
    }
}
