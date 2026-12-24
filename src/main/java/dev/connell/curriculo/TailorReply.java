package dev.connell.curriculo;

import java.util.List;
import java.util.Objects;

import tools.jackson.databind.json.JsonMapper;

/**
 * The AI's reply to a tailoring prompt. It differs from the {@link TailorResponse} sent to the page in that
 * each matched requirement names the part that supports it, so that code can check it.
 */
record TailorReply(List<TailorResponse.Section> sections, List<Match> matched, List<String> gaps,
        List<TailorResponse.Flag> flags) {

    TailorReply {
        sections = List.copyOf(sections);
        matched = List.copyOf(matched);
        gaps = List.copyOf(gaps);
        flags = List.copyOf(flags);
    }

    /** A requirement of the advert, and the ID of the part said to support it, or null if none is named. */
    record Match(String requirement, String partId) {
        Match {
            Objects.requireNonNull(requirement);
        }
    }

    /**
     * Reads a reply, or returns null if it is JSON's null. {@code tailor-v1} gives each matched requirement
     * as plain text, naming no part; only the harness reads replies that way.
     */
    static TailorReply read(JsonMapper json, String reply, boolean namesParts) {
        if (namesParts) {
            return json.readValue(reply, TailorReply.class);
        }
        var plain = json.readValue(reply, TailorResponse.class);
        return plain == null ? null : new TailorReply(plain.sections(),
                plain.matched().stream().map(requirement -> new Match(requirement, null)).toList(),
                plain.gaps(), plain.flags());
    }
}
