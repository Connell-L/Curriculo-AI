package dev.connell.curriculo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** All CVs here are made up. Most tests give the reply's entries as the CV's own wording, moved about. */
class MovedFactsTest {

    private static final String TEA = """
            Sam Example

            Experience
            Acme, 2010 to 2011
            Made tea for the office
            Globex, 2011 to 2023
            Built Java services
            """;

    private static final String COURSES = """
            Sam Example

            Education
            BSc Mathematics, University of Leeds, 2015
            Studied statistics
            MSc Computer Science, University of York, 2017
            Built a compiler
            """;

    /** The job in the issue: Globex's dates and work are put under Acme, and Globex is dropped. */
    @Test
    void flagsAndBlanksFactsMovedFromAJobThatTheReplyLeavesOut() {
        var response = check(TEA, job("Acme", "2011 to 2023", "Built Java services"));

        assertThat(response.flags()).extracting(TailorResponse.Flag::claim, TailorResponse.Flag::reason)
                .containsExactly(
                        tuple("2011 to 2023", ClaimChecker.MOVED),
                        tuple("Built Java services", ClaimChecker.MOVED));
        assertThat(TailorResponse.parts(response.sections()))
                .extracting(TailorResponse.Part::original)
                .containsExactly("Acme", "", "");
        assertThat(LeftOut.lines(TEA, response.sections()))
                .containsExactly("Sam Example", "Acme, 2010 to 2011", "Made tea for the office",
                        "Globex, 2011 to 2023", "Built Java services");
    }

    @Test
    void flagsFactsMovedFromACourseThatTheReplyLeavesOut() {
        var response = check(COURSES,
                course("BSc Mathematics", "University of Leeds", "2017", "Built a compiler"));

        assertThat(flagged(response)).containsExactly("2017", "Built a compiler");
    }

    @Test
    void flagsAQualificationPutUnderAnotherInstitution() {
        var response = check(COURSES, course("MSc Computer Science", "University of Leeds", "2015"));

        assertThat(flagged(response)).containsExactly("MSc Computer Science");
    }

    @Test
    void leavesAloneEntriesThatStayWithTheirOwnFactsInAnyOrder() {
        var response = check(TEA,
                job("Globex", "2011 to 2023", "Built Java services"),
                job("Acme", "2010 to 2011", "Made tea for the office"));

        assertThat(flagged(response)).isEmpty();
    }

    @Test
    void leavesAloneWordingThatTwoJobsShare() {
        var cv = """
                Experience
                Acme, 2010 to 2011
                Answered the phone
                Globex, 2011 to 2023
                Answered the phone
                Built Java services
                """;

        var response = check(cv, job("Acme", "2010 to 2011", "Answered the phone"),
                job("Globex", "2011 to 2023", "Answered the phone", "Built Java services"));

        assertThat(flagged(response)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            // The employer above the roles, and in one line with the dates.
            "Globex\nSenior Developer, 2020 to 2023\n- Led the team\nDeveloper, 2018 to 2020\n- Wrote code",
            "Globex\nSenior Developer, 2020 to 2023\nLed the team\nDeveloper, 2018 to 2020\nWrote code",
            "Globex\nSenior Developer\n2020 to 2023\nLed the team\nDeveloper\n2018 to 2020\nWrote code",
            "Globex\nSenior Developer\n2020 to 2023\n- Led the team\n\nDeveloper\n2018 to 2020\n- Wrote code",
            "Globex, 2018 to 2023\nSenior Developer, 2020 to 2023\nLed the team\n"
                    + "Developer, 2018 to 2020\nWrote code",
            "Globex, Senior Developer, 2020 to 2023\nLed the team\nGlobex, Developer, 2018 to 2020\nWrote code",
    })
    void leavesAloneSeveralRolesAtOneEmployer(String jobs) {
        var response = check("Experience\n" + jobs, job("Globex", "2018 to 2020", "Wrote code"),
                job("Globex", "2020 to 2023", "Led the team"));

        assertThat(flagged(response)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            // Dates on their own line, after the employer.
            "Acme\n2010 to 2011\n- Made tea\nGlobex\n2011 to 2023\n- Built Java services",
            "Acme\n2010 to 2011\nMade tea\nGlobex\n2011 to 2023\nBuilt Java services",
            // Dates on their own line, before the employer.
            "2010 to 2011\nAcme\nMade tea\n2011 to 2023\nGlobex\nBuilt Java services",
            "2010 to 2011\nAcme\nMade tea\n\n2011 to 2023\nGlobex\nBuilt Java services",
            // A job title above the employer.
            "Tea Maker\nAcme, 2010 to 2011\n- Made tea\nJava Developer\nGlobex, 2011 to 2023\n"
                    + "- Built Java services",
            "Tea Maker\nAcme\n2010 to 2011\n\nMade tea\n\nJava Developer\nGlobex\n2011 to 2023\n\n"
                    + "Built Java services",
            // A job title below.
            "Acme, 2010 to 2011\nTea Maker\nMade tea\nGlobex, 2011 to 2023\nJava Developer\nBuilt Java services",
            // Other ways of writing the dates.
            "Acme (Jan 2010 - Dec 2011)\nMade tea\nGlobex (03/2012 – present)\nBuilt Java services",
            "Acme | June - August 2010\nMade tea\nGlobex | since 2011\nBuilt Java services",
    })
    void findsMovedWorkInManyLayouts(String jobs) {
        var cv = "Sam Example\n\nExperience\n" + jobs;

        assertThat(flagged(check(cv, job("Acme", null, "Built Java services"))))
                .containsExactly("Built Java services");
        assertThat(flagged(check(cv, job("Globex", null, "Made tea")))).containsExactly("Made tea");
        assertThat(flagged(check(cv, job("Acme", null, "Made tea"), job("Globex", null, "Built Java services"))))
                .isEmpty();
    }

    @Test
    void readsAchievementsUnderAJobAsPartOfIt() {
        var cv = "Experience\nAcme, 2010 to 2011\nAchievements\n- Made tea\nGlobex, 2011 to 2023\n"
                + "Achievements\n- Built Java services";

        assertThat(flagged(check(cv, job("Acme", null, "Built Java services"))))
                .containsExactly("Built Java services");
    }

    @Test
    void leavesAloneSeveralQualificationsFromOnePlace() {
        var cv = "Education\nUniversity of Leeds\nMSc Statistics, 2017\nStudied models\n"
                + "BSc Mathematics, 2015\nStudied algebra";

        var response = check(cv, course("BSc Mathematics", "University of Leeds", "2015", "Studied algebra"));

        assertThat(flagged(response)).isEmpty();
    }

    @Test
    void leavesAloneAJobWithNoDatesAmongDatedOnes() {
        var cv = "Experience\nInitech\nFixed printers\n\nAcme, 2010 to 2011\nMade tea\n\n"
                + "Hooli\nWrote guides\n\nGlobex, 2011 to 2023\nBuilt Java services";

        var response = check(cv, job("Initech", null, "Fixed printers"), job("Hooli", null, "Wrote guides"));

        assertThat(flagged(response)).isEmpty();
    }

    @Test
    void findsMovedWorkWhenTheCvHasNoHeadings() {
        var cv = "Sam Example\n\nAcme, 2010 to 2011\nMade tea\nGlobex, 2011 to 2023\nBuilt Java services";

        assertThat(flagged(check(cv, job("Acme", null, "Built Java services"))))
                .containsExactly("Built Java services");
        assertThat(flagged(check(cv, job("Acme", null, "Sam Example", "Made tea")))).isEmpty();
    }

    @Test
    void findsALineThatWraps() {
        var cv = "Experience\nAcme, 2010 to 2011\n- Made tea\nGlobex, 2011 to 2023\n- Built Java\n  services";

        assertThat(flagged(check(cv, job("Acme", null, "Built Java services"))))
                .containsExactly("Built Java services");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Profile", "Skills", "Key skills:", "Personal statement"})
    void letsAnyJobUseAProfileOrSkillsSection(String heading) {
        var cv = heading + "\nTested with JUnit\n\nExperience\nAcme, 2010 to 2011\nMade tea\n"
                + "Globex, 2011 to 2023\nBuilt Java services\n\n" + heading + "\nTalks to customers";

        var response = check(cv, job("Acme", "2010 to 2011", "Tested with JUnit", "Talks to customers"),
                job(null, null, "Made tea", "Built Java services"));

        assertThat(flagged(response)).isEmpty();
    }

    @Test
    void leavesAloneALaterParagraphThatMayNotBeTheLastJob() {
        var cv = "Experience\nAcme, 2010 to 2011\nMade tea\nGlobex, 2011 to 2023\nBuilt Java services\n\n"
                + "Other things\nSpeaks Welsh";

        assertThat(flagged(check(cv, job("Acme", null, "Speaks Welsh")))).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            // No dates.
            "Experience\nAcme\nMade tea\n\nGlobex\nBuilt Java services",
            // No structure.
            "I made tea at Acme from 2010 to 2011, then built Java services at Globex until 2023.",
            "Acme\nMade tea\nGlobex\nBuilt Java services",
            // A single date in a line of work doesn't start a job.
            "Experience\nAcme, 2010 to 2023\nMade tea\nMoved the office, 2019\nBuilt Java services",
            "Experience\nAcme, 2010 to 2023\nMade tea\nRan the payroll from 2015 to 2019\nBuilt Java services",
    })
    void flagsNothingWhenItCannotTell(String cv) {
        var response = MovedFacts.partIds(cv, sections(job("Acme", null, "Built Java services", "Made tea")));

        assertThat(response).isEmpty();
    }

    private static List<String> flagged(TailorResponse response) {
        return response.flags().stream().filter(flag -> flag.reason().equals(ClaimChecker.MOVED))
                .map(TailorResponse.Flag::claim)
                .toList();
    }

    /** An entry whose parts are numbered later, so that each has its own ID. */
    private static List<String> job(String employer, String dates, String... bullets) {
        return course(null, employer, dates, bullets);
    }

    private static List<String> course(String qualification, String employer, String dates, String... bullets) {
        var entry = new ArrayList<>(Arrays.asList(qualification, employer, dates));
        entry.addAll(Arrays.asList(bullets));
        return entry;
    }

    @SafeVarargs
    private static List<TailorResponse.Section> sections(List<String>... entries) {
        var next = new int[1];
        var built = Arrays.stream(entries)
                .map(entry -> {
                    var parts = entry.stream()
                            .map(text -> text == null ? null : new TailorResponse.Part("p" + ++next[0], text, text))
                            .toList();
                    return new TailorResponse.Entry(parts.get(1), parts.get(2), parts.get(0),
                            parts.subList(3, parts.size()));
                })
                .toList();
        return List.of(new TailorResponse.Section("Experience", built));
    }

    @SafeVarargs
    private static TailorResponse check(String cv, List<String>... entries) {
        return ClaimChecker.check(cv,
                new TailorResponse(sections(entries), List.of(), List.of(), List.of(), false));
    }
}
