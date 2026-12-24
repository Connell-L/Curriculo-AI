package dev.connell.curriculo;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** All CVs here are made up. */
class LeftOutTest {

    @Test
    void listsTheUnusedLinesInTheCvsOrder() {
        var cv = """
                Sam Example

                Experience
                Developer, Acme Ltd
                Helped maintain Java services
                Barista, Example Cafe
                Made coffee for customers
                Education
                BSc Computer Science
                """;

        assertThat(leftOut(cv, "Sam Example", "Developer", "Acme Ltd", "Helped maintain Java services"))
                .containsExactly("Barista, Example Cafe", "Made coffee for customers", "Education",
                        "BSc Computer Science");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Acme Ltd, Jan 2020 to Mar 2023",
            "Acme Ltd | Jan 2020 to Mar 2023",
            "  • Acme Ltd\t\tJan 2020 to Mar 2023",
    })
    void usesALineSplitAcrossParts(String line) {
        assertThat(leftOut(line, "Acme Ltd", "Jan 2020 to Mar 2023")).isEmpty();
    }

    @Test
    void usesEveryLineThatOnePartCovers() {
        var cv = "Helped maintain Java services for a\nbooking system used by\n  three shops\nWrote tests";

        assertThat(leftOut(cv, "Helped maintain Java services for a booking system used by three shops"))
                .containsExactly("Wrote tests");
    }

    // A line counts as used once half of its words are.
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Languages: Java                                                   | Java          | true",
            "Java, Python and Docker                                           | Java, Python  | true",
            "Helped maintain Java services and mentored two new starters       | Java          | false",
            "Wrote tests for the Java booking service used by all of the shops | Java          | false",
    })
    void listsALineThatIsMostlyUnused(String line, String original, boolean used) {
        assertThat(leftOut(line, original)).isEqualTo(used ? List.of() : List.of(line));
    }

    @Test
    void usesAShortOriginalWhereItIsTheWholeLine() {
        var cv = "Java services for shops\nJava\nRan the Java user group for two years";

        assertThat(leftOut(cv, "Java"))
                .containsExactly("Java services for shops", "Ran the Java user group for two years");
    }

    @Test
    void prefersALineOfItsOwnToTwoLinesThatReadTheSame() {
        assertThat(leftOut("Java\nPython\nJava, Python", "Java, Python", "Java", "Python")).isEmpty();
    }

    @Test
    void needsAPartForEachCopyOfARepeatedLine() {
        var cv = "Wrote unit tests\nFixed bugs\nWrote unit tests";

        assertThat(leftOut(cv, "Wrote unit tests", "Fixed bugs")).containsExactly("Wrote unit tests");
        assertThat(leftOut(cv, "Wrote unit tests", "Fixed bugs", "Wrote unit tests")).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"• ", "- ", "– ", "* ", "·", "▪ ", "\uF0B7 ", "o ", "1. ", "12) "})
    void ignoresBulletMarkers(String marker) {
        var cv = marker + "Fixed bugs\n" + marker + "Wrote tests\n" + marker;

        assertThat(leftOut(cv, "Fixed bugs")).containsExactly("Wrote tests");
        assertThat(leftOut(cv, marker + "Fixed bugs", marker + "Wrote tests")).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "FIXED  BUGS\u00a0on the shop's website   | fixed bugs on the shop's website",
            "Fixed the shop’s “checkout” page         | Fixed the shop's \"checkout\" page",
            "Fixed the shop's ‘checkout’ page.        | Fixed the shop’s 'checkout' page",
            "Ran the Research & Development team      | Ran the Research and Development team",
    })
    void ignoresDifferencesInSpacingCaseAndPunctuation(String line, String original) {
        assertThat(leftOut(line, original)).isEmpty();
    }

    @Test
    void tellsSimilarLanguageNamesApart() {
        assertThat(leftOut("C++\nC#\nC", "C#")).containsExactly("C++", "C");
    }

    @Test
    void doesNotListTheHeadingOfASectionInTheResult() {
        var cv = "PROFILE:\nTidy coder\nWork history\nAcme Ltd\nSchooling\nExample University\nInterests\nHiking";
        var response = response("Profile", "Tidy coder").sections().getFirst();
        // "Work history" has been renamed, and "Schooling" is the CV's own unusual heading.
        var experience = response("Experience", "Acme Ltd").sections().getFirst();
        var education = response("Schooling", "Example University").sections().getFirst();

        assertThat(LeftOut.lines(cv, List.of(response, experience, education)))
                .containsExactly("Interests", "Hiking");
    }

    @Test
    void doesNotUseALineForAPartThatShowsNothing() {
        var part = new TailorResponse.Part("p1", "Fixed bugs", "");
        var entry = new TailorResponse.Entry(null, null, null, List.of(part));
        var section = new TailorResponse.Section("CV", List.of(entry));

        assertThat(LeftOut.lines("Fixed bugs", List.of(section))).containsExactly("Fixed bugs");
    }

    private static List<String> leftOut(String cv, String... originals) {
        return LeftOut.lines(cv, response("CV", originals).sections());
    }

    private static TailorResponse response(String heading, String... originals) {
        List<TailorResponse.Part> parts = new ArrayList<>();
        for (var original : originals) {
            parts.add(new TailorResponse.Part("p" + parts.size(), original, "Reworded"));
        }
        var section = new TailorResponse.Section(heading,
                List.of(new TailorResponse.Entry(null, null, null, parts)));
        return new TailorResponse(List.of(section), List.of(), List.of(), List.of(), false);
    }
}
