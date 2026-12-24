package dev.connell.curriculo;

import java.util.Locale;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HealthController {

    private final String mode;

    public HealthController(@Value("${ai.mode}") String mode) {
        this.mode = mode.toLowerCase(Locale.ROOT);
    }

    /** The mode lets the page say whether the user's text goes to an AI provider. */
    @GetMapping("/api/health")
    public Map<String, String> health() {
        return Map.of("status", "ok", "ai", mode);
    }
}
