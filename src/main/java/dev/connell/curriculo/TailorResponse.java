package dev.connell.curriculo;

import java.util.List;
import java.util.Objects;

/** The labelled CV returned by POST /api/tailor. See the API section of docs/architecture.md. */
public record TailorResponse(
        List<Section> sections,
        List<String> matched,
        List<String> gaps,
        List<Flag> flags,
        boolean aiCheckCompleted) {

    // The constructors reject missing values, so that an incomplete AI reply counts as invalid.
    // List.copyOf rejects a null list and null items.
    public TailorResponse {
        sections = List.copyOf(sections);
        matched = List.copyOf(matched);
        gaps = List.copyOf(gaps);
        flags = List.copyOf(flags);
    }

    public record Section(String heading, List<Entry> entries) {
        public Section {
            Objects.requireNonNull(heading);
            entries = List.copyOf(entries);
        }
    }

    /** One job, course or block of text. A field that doesn't apply is null. */
    public record Entry(Part employer, Part dates, Part qualification, List<Part> bullets) {
        public Entry {
            bullets = List.copyOf(bullets);
        }
    }

    /** A piece of the CV. Its ID is unique within the response. */
    public record Part(String id, String original, String tailored) {
        public Part {
            Objects.requireNonNull(id);
            Objects.requireNonNull(original);
            Objects.requireNonNull(tailored);
        }
    }

    public record Flag(String partId, String claim, String reason) {
        public Flag {
            Objects.requireNonNull(partId);
            Objects.requireNonNull(claim);
            Objects.requireNonNull(reason);
        }
    }
}
