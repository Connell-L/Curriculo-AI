package dev.connell.curriculo;

import java.util.List;

/** The labelled CV returned by POST /api/tailor. See the API section of docs/architecture.md. */
public record TailorResponse(
        List<Section> sections,
        List<String> matched,
        List<String> gaps,
        List<Flag> flags,
        boolean aiCheckCompleted) {

    public record Section(String heading, List<Entry> entries) {
    }

    /** One job, course or block of text. A field that doesn't apply is null. */
    public record Entry(Part employer, Part dates, Part qualification, List<Part> bullets) {
    }

    /** A piece of the CV. Its ID is unique within the response. */
    public record Part(String id, String original, String tailored) {
    }

    public record Flag(String partId, String claim, String reason) {
    }
}
