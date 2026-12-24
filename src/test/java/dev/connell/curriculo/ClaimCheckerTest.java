package dev.connell.curriculo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** All CVs here are made up. */
class ClaimCheckerTest {

    private static final String CV = """
            Sam Example
            Software Developer, Acme & Sons Ltd, Jan 2020 to 03/2023
            Helped maintain 12 Java services for 10,000 users
            Saved £50k a year by moving files to S3
            Junior Developer, Example Labs, June - August 2018
            BSc (Hons) Computer Science, First Class, 2019
            """;

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Led a team of 5 developers                | 5
            Led a team of five developers             | five
            Cut costs by 40%                          | 40
            Led a team of twenty                      | twenty
            Wrote thirty-five services                | thirty-five
            Supported 10 million users                | 10 million
            Served 1,000,000 users                    | 1,000,000
            Raised uptime to 99.9%                    | 99.9
            Joined in Feb 2020                        | Feb 2020
            Promoted in 2021                          | 2021
            Released it on 01/04/2023                 | 01/04/2023
            Gained an MSc in Data Science             | MSc
            AWS Certified developer                   | Certified
            Has an M.Sc. in Data Science              | M.Sc
            Joined in  FEB  2021                      | FEB  2021
            Moved 3 teams to S3                       | 3
            """)
    void flagsAFalseClaimInABullet(String tailored, String claim) {
        var result = check(entry(null, null, null, part("Helped maintain 12 Java services", tailored)));

        assertThat(result.flags()).extracting(TailorResponse.Flag::partId, TailorResponse.Flag::claim)
                .contains(tuple("p1", claim));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Maintained twelve Java services
            Supported 10000 users
            Supported 10k users
            Supported ten thousand users
            Supported 10 thousand users
            Saved £50,000 a year
            Moved files to Amazon S3 and log4j2
            Was one of the maintainers
            Worked there from January 2020 to March 2023
            Worked there from 01/2020 to Mar '23
            Worked there from 2020-01 to 2023-03
            Started on 6th January 2020
            Interned from Jun 2018 to Aug 2018
            Worked there from 2020 to 2023
            May improve 12 services
            """)
    void acceptsTheSameFactWrittenAnotherWay(String tailored) {
        var result = check(entry(null, null, null, part("Helped maintain 12 Java services", tailored)));

        assertThat(result.flags()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            Acme & Sons Ltd      | 0
            Acme and Sons        | 0
            ACME & SONS LIMITED  | 0
            Globex               | 1
            Acme Holdings        | 1
            Example Laboratories | 1
            """)
    void flagsAnEmployerThatIsNotInTheCv(String tailored, int flags) {
        var result = check(entry(part("Acme & Sons Ltd", tailored), null, null));

        assertThat(result.flags()).hasSize(flags);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            BSc Computer Science                            | 0
            B.Sc. (Hons) in Computer Science                | 0
            Bachelor of Science degree in Computer Science  | 0
            First Class BSc (Honours) Computer Science      | 1
            BSc Computer Science (First Class)              | 0
            MSc Computer Science                            | 1
            BSc Mathematics                                 | 1
            BSc Computer Science, Distinction               | 1
            """)
    void flagsAQualificationThatIsNotInTheCv(String tailored, int flags) {
        var result = check(entry(null, null, part("BSc (Hons) Computer Science", tailored)));

        assertThat(result.flags()).hasSize(flags);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            01/2020 - 03/2023        | 0
            January 2020 – March 2023 | 0
            Jan 2019 to Mar 2023     | 1
            Jan 2020 to Present      | 1
            """)
    void checksTheDatesField(String tailored, int flags) {
        var result = check(entry(null, part("Jan 2020 to 03/2023", tailored), null));

        assertThat(result.flags()).hasSize(flags);
    }

    @Test
    void flagsAndBlanksOriginalWordingThatIsNotInTheCv() {
        var result = check(entry(null, null, null,
                part("Managed the Java team", "Managed the Java team"),
                new TailorResponse.Part("p2", "", "Mentored juniors"),
                new TailorResponse.Part("p3", "maintain 1", "maintain 1")));

        assertThat(result.sections().getFirst().entries().getFirst().bullets())
                .extracting(TailorResponse.Part::original)
                .containsExactly("", "", "");
        assertThat(result.flags()).extracting(TailorResponse.Flag::partId).contains("p1", "p2", "p3");
    }

    @Test
    void acceptsOriginalWordingThatWrapsOverLines() {
        var original = "10,000 users Saved £50k a year";
        var result = check(entry(null, null, null, part(original, original)));

        assertThat(result.flags()).isEmpty();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "Ran the “Sunrise” project     | Ran the \"Sunrise\" project",
            "Ran the \"Sunrise\" project   | Ran the “Sunrise” project",
            "Ran the ‘Sunrise’ project     | Ran the 'Sunrise' project",
    })
    void acceptsOriginalWordingWithOtherQuoteMarks(String line, String original) {
        var result = ClaimChecker.check(line, response(entry(null, null, null, part(original, original))));

        assertThat(result.flags()).isEmpty();
    }

    @Test
    void keepsTheFlagsFromTheAi() {
        var aiFlag = new TailorResponse.Flag("p1", "Led", "The original says 'helped'");
        var response = response(entry(null, null, null, part("Sam Example", "Sam Example, 7 awards")), aiFlag);

        var result = ClaimChecker.check(CV, response);

        assertThat(result.flags()).extracting(TailorResponse.Flag::claim).containsExactly("Led", "7");
    }

    private static final String HEADED_CV = """
            Sam Example
            Work history
            Programmes I have run:
            Skills: Java, Python
            • Mentored two starters
            Helped the team move to Kubernetes.
            I am a certified AWS architect with many years of experience
            Research & Development
            """;

    @ParameterizedTest
    @ValueSource(strings = {
            // Standard, or fake mode's.
            "Experience", "EDUCATION", "  Technical   skills: ", "Education & Training", "CV", "Other",
            // A line of the CV, or what comes before its colon.
            "Work history", "WORK  HISTORY", "work-history", "Programmes I have run", "Skills",
            "Skills: Java, Python", "Research and development", "Sam Example",
    })
    void keepsAHeadingThatIsStandardOrInTheCv(String heading) {
        assertThat(headingFor(heading)).isEqualTo(heading);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Certified AWS architect, 15 years, MSc",
            // Words from the middle of a line, or only part of one.
            "AWS architect", "Certified", "Java", "Work",
            // A bulleted line, a sentence and a long line.
            "Mentored two starters", "Helped the team move to Kubernetes",
            "I am a certified AWS architect with many years of experience",
            "★★★",
    })
    void replacesAnyOtherHeadingAndKeepsWhatIsUnderIt(String heading) {
        var bullet = part("Sam Example", "Sam Example");
        var section = new TailorResponse.Section(heading, List.of(entry(null, null, null, bullet)));

        var result = ClaimChecker.check(HEADED_CV,
                new TailorResponse(List.of(section), List.of(), List.of(), List.of(), false));

        assertThat(result.sections().getFirst().heading()).isEqualTo("Other");
        assertThat(result.sections().getFirst().entries()).isEqualTo(section.entries());
    }

    @Test
    void leavesABlankHeadingBlank() {
        assertThat(headingFor("  ")).isEmpty();
    }

    private static String headingFor(String heading) {
        var section = new TailorResponse.Section(heading, List.of());
        return ClaimChecker.check(HEADED_CV,
                new TailorResponse(List.of(section), List.of(), List.of(), List.of(), false))
                .sections().getFirst().heading();
    }

    private static TailorResponse.Part part(String original, String tailored) {
        return new TailorResponse.Part("p1", original, tailored);
    }

    private static TailorResponse.Entry entry(TailorResponse.Part employer, TailorResponse.Part dates,
            TailorResponse.Part qualification, TailorResponse.Part... bullets) {
        return new TailorResponse.Entry(employer, dates, qualification, List.of(bullets));
    }

    private static TailorResponse response(TailorResponse.Entry entry, TailorResponse.Flag... flags) {
        var section = new TailorResponse.Section("Experience", List.of(entry));
        return new TailorResponse(List.of(section), List.of(), List.of(), List.of(flags), true);
    }

    private static TailorResponse check(TailorResponse.Entry entry) {
        return ClaimChecker.check(CV, response(entry));
    }
}
