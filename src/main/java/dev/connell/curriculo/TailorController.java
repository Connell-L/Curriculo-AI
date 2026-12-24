package dev.connell.curriculo;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import jakarta.servlet.http.HttpServletRequest;

@RestController
public class TailorController {

    static final int MAX_CV_LENGTH = 12_000;
    static final int MAX_ADVERT_LENGTH = 8_000;

    private final CvTailor tailor;
    private final Limits limits;

    public TailorController(CvTailor tailor, Limits limits) {
        this.tailor = tailor;
        this.limits = limits;
    }

    @PostMapping("/api/tailor")
    public TailorResponse tailor(@RequestBody TailorRequest request, HttpServletRequest http) {
        check("cv", request.cv(), MAX_CV_LENGTH);
        check("advert", request.advert(), MAX_ADVERT_LENGTH);
        // After validation, so that a rejected input doesn't use up one of the visitor's CVs.
        limits.admit(http);
        return tailor.tailor(request);
    }

    // Checked by hand: Spring's @Valid errors log the rejected value, and CVs must not be logged.
    private static void check(String field, String value, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, field + " is required");
        }
        if (value.length() > maxLength) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST, field + " must be at most " + maxLength + " characters");
        }
    }
}
