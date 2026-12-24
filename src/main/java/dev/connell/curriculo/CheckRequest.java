package dev.connell.curriculo;

import java.util.List;

/**
 * What the AI claim check reads: the original CV, and the parts that tailoring reworded or moved to
 * another job or course.
 */
public record CheckRequest(String cv, List<Part> parts) {

    /**
     * A part with the job or course it is under, so that claims are judged for that one. Each of
     * {@code employer}, {@code dates} and {@code qualification} is the CV's wording, or null if the entry
     * has none that the CV supports there.
     */
    public record Part(String id, String original, String tailored, String employer, String dates,
            String qualification) {
    }
}
