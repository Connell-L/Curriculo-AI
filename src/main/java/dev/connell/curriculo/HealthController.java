package dev.connell.curriculo;

import java.util.Locale;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HealthController {

    private final Health health;

    public HealthController(@Value("${ai.mode}") String mode, Limits limits) {
        health = new Health("ok", mode.toLowerCase(Locale.ROOT), new PageLimits(
                limits.visitorCvs(), TailorController.MAX_CV_LENGTH, TailorController.MAX_ADVERT_LENGTH));
    }

    /**
     * The mode lets the page say whether the user's text goes to an AI provider, and the limits let it
     * state and check the ones this server applies.
     */
    @GetMapping("/api/health")
    public Health health() {
        return health;
    }

    record Health(String status, String ai, PageLimits limits) {
    }

    record PageLimits(int cvsPerVisitorPerDay, int cvLength, int advertLength) {
    }
}
