package dev.connell.curriculo;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The free check: flags numbers, dates, employers and qualifications in the tailored CV that aren't in
 * the original, and parts moved to another job or course. It replaces section headings that are neither
 * standard nor in the CV. It compares text only, so reworded and exaggerated claims are left to the AI
 * check.
 */
final class ClaimChecker {

    private static final String MONTH = "(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?"
            + "|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)(?![a-z])\\.?";
    private static final String YEAR = "((?:19|20)\\d\\d|'\\d\\d)(?!\\d)";
    private static final String DAY = "\\d{1,2}(?:st|nd|rd|th)?";

    /** 2020-01 or 2020-01-31. */
    private static final Pattern ISO_DATE = Pattern.compile(
            "(?<!\\d)((?:19|20)\\d\\d)-(0[1-9]|1[0-2])(?:-\\d\\d)?(?!\\d)");
    /** 01/2020 or 31/01/2020, day first. */
    private static final Pattern NUMERIC_DATE = Pattern.compile(
            "(?<![\\d/.])(?:\\d{1,2}[/.-])?(0?[1-9]|1[0-2])[/.-]((?:19|20)\\d\\d)(?!\\d)");
    /** The first month of "Jan to Mar 2020", which takes its year from the second. */
    private static final Pattern RANGE_START = Pattern.compile("(?<![a-z])" + MONTH
            + "(?=\\s*(?:-|–|—|to)\\s*(?:" + DAY + "\\s+)?" + MONTH + ",?\\s*" + YEAR + ")");
    /** Jan 2020, 3 January 2020 or January 3, 2020. */
    private static final Pattern NAMED_DATE = Pattern.compile("(?<![a-z\\d])(?:" + DAY + "\\s+(?:of\\s+)?)?"
            + MONTH + ",?\\s*(?:" + DAY + ",?\\s+)?" + YEAR);
    private static final Pattern LONE_YEAR = Pattern.compile("(?<![\\p{L}\\d.])((?:19|20)\\d\\d)(?!\\d|\\.\\d)");

    // Digits inside a name, such as S3 or log4j, aren't counted. "One" is too common to count on its own.
    private static final List<String> UNITS = List.of("one", "two", "three", "four", "five", "six", "seven",
            "eight", "nine", "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen",
            "seventeen", "eighteen", "nineteen");
    private static final List<String> TENS = List.of(
            "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety");
    private static final Pattern NUMBER = Pattern.compile(
            "(?:(?<![\\p{L}\\d])(?<![\\p{L}\\d]\\.)(?<digits>\\d+(?:\\.\\d+)?)"
            + "|\\b(?<tens>" + String.join("|", TENS) + ")(?:[ -](?<unit>" + String.join("|", UNITS.subList(0, 9))
            + "))?\\b"
            + "|\\b(?<word>" + String.join("|", UNITS.subList(1, UNITS.size())) + ")\\b)"
            + "(?:\\s?(?<scale>k|m|bn|thousand|million|billion)\\b)?");

    private static final Pattern ONGOING = Pattern.compile("\\b(present|current|now|ongoing|to date)\\b");

    /** The reason given for a part moved from another job or course. */
    static final String MOVED = "Your CV has this under a different job or course";

    /** Shown in place of a heading that isn't accepted. It claims nothing about what is under it. */
    static final String OTHER_HEADING = "Other";
    /** Headings accepted besides {@link LeftOut#HEADINGS}. Fake mode uses "CV". */
    private static final Set<String> EXTRA_HEADINGS = Set.of("cv", "other");
    /** Longer lines of the CV are sentences or details, not headings. */
    private static final int MOST_WORDS_IN_A_HEADING = 6;

    private static final List<String> QUALIFICATION_WORDS = List.of(
            "bsc", "beng", "msc", "meng", "mba", "phd", "hnd", "pgce", "certified", "chartered", "diploma",
            "doctorate");

    /** Month is 0 if only the year is given. */
    private record Date(int year, int month, String text) {
        boolean isIn(List<Date> dates) {
            return dates.stream().anyMatch(d -> d.year == year && (month == 0 || d.month == month));
        }
    }

    private record Number(BigDecimal value, String text) {}

    private record Facts(List<Date> dates, List<Number> numbers) {}

    private final String cvText;
    private final Facts cvFacts;
    private final String cvNames;
    private final String cvQualifications;
    private final Set<String> cvHeadings;
    private final List<TailorResponse.Flag> flags = new ArrayList<>();

    private ClaimChecker(String cv) {
        cvText = simplify(cv);
        cvFacts = facts(cvText);
        cvNames = names(cv);
        cvQualifications = qualifications(cv);
        cvHeadings = headings(cv);
    }

    /**
     * Returns the response with a flag added for each unsupported claim. A heading can't be flagged, so one
     * that isn't accepted is replaced. A part whose original wording isn't in the CV has it blanked, so that
     * made-up wording is never shown as the user's own. So does a moved part, so that keeping the original
     * can't leave it under the wrong job.
     */
    static TailorResponse check(String cv, TailorResponse response) {
        var checker = new ClaimChecker(cv);
        checker.flags.addAll(response.flags());
        var sections = response.sections().stream()
                .map(section -> new TailorResponse.Section(checker.heading(section.heading()),
                        section.entries().stream().map(checker::check).toList()))
                .toList();
        var moved = MovedFacts.partIds(cv, sections);
        TailorResponse.parts(sections)
                .filter(part -> moved.contains(part.id()))
                .forEach(part -> checker.flag(part, part.tailored(), MOVED));
        return new TailorResponse(sections.stream().map(section -> blank(section, moved)).toList(),
                response.matched(), response.gaps(), checker.flags, response.aiCheckCompleted());
    }

    /** A blank heading is left blank, as the page shows none. */
    private String heading(String heading) {
        if (heading.isBlank()) {
            return "";
        }
        var name = headingName(heading);
        return LeftOut.HEADINGS.contains(name) || EXTRA_HEADINGS.contains(name) || cvHeadings.contains(name)
                ? heading
                : OTHER_HEADING;
    }

    /**
     * The lines of the CV that could be headings: a line of its own, or the words before its colon, as in
     * "Skills: Java". Words from the middle of a line, and bulleted lines, don't count.
     */
    private static Set<String> headings(String cv) {
        return cv.lines()
                .map(String::strip)
                .filter(line -> !LeftOut.MARKER.matcher(line).find())
                .flatMap(line -> {
                    int colon = line.indexOf(':');
                    var label = colon < 0 ? Stream.<String>empty() : Stream.of(line.substring(0, colon));
                    return Stream.concat(line.endsWith(".") ? Stream.empty() : Stream.of(line), label);
                })
                .filter(candidate -> LeftOut.words(candidate).size() <= MOST_WORDS_IN_A_HEADING)
                .map(ClaimChecker::headingName)
                .filter(name -> !name.isEmpty())
                .collect(Collectors.toSet());
    }

    /** Ignores case, spacing and punctuation. */
    private static String headingName(String text) {
        return String.join(" ", LeftOut.words(text));
    }

    private static TailorResponse.Section blank(TailorResponse.Section section, Set<String> ids) {
        return new TailorResponse.Section(section.heading(), section.entries().stream()
                .map(entry -> new TailorResponse.Entry(blank(entry.employer(), ids), blank(entry.dates(), ids),
                        blank(entry.qualification(), ids),
                        entry.bullets().stream().map(part -> blank(part, ids)).toList()))
                .toList());
    }

    private static TailorResponse.Part blank(TailorResponse.Part part, Set<String> ids) {
        return part != null && ids.contains(part.id())
                ? new TailorResponse.Part(part.id(), "", part.tailored())
                : part;
    }

    private TailorResponse.Entry check(TailorResponse.Entry entry) {
        var employer = check(entry.employer());
        if (employer != null && !contains(cvNames, names(employer.tailored()))) {
            flag(employer, employer.tailored(), "This employer isn't in your CV");
        }
        var dates = check(entry.dates());
        if (dates != null) {
            var ongoing = ONGOING.matcher(simplify(dates.tailored()));
            if (ongoing.find() && !ONGOING.matcher(cvText).find()) {
                flag(dates, ongoing.group(), "Your CV doesn't say this is ongoing");
            }
        }
        var qualification = check(entry.qualification());
        if (qualification != null) {
            checkQualification(qualification);
        }
        var bullets = entry.bullets().stream().map(this::check).toList();
        bullets.forEach(this::checkQualificationWords);
        return new TailorResponse.Entry(employer, dates, qualification, bullets);
    }

    /** The checks that apply to every part. */
    private TailorResponse.Part check(TailorResponse.Part part) {
        if (part == null) {
            return null;
        }
        if (!isQuoteFromCv(part.original())) {
            part = new TailorResponse.Part(part.id(), "", part.tailored());
            flag(part, part.tailored(), "This has no matching wording in your CV");
        }
        var facts = facts(simplify(part.tailored()));
        for (var date : facts.dates()) {
            if (!date.isIn(cvFacts.dates())) {
                flag(part, date.text(), "This date isn't in your CV");
            }
        }
        for (var number : facts.numbers()) {
            if (cvFacts.numbers().stream().noneMatch(n -> n.value().compareTo(number.value()) == 0)) {
                flag(part, number.text(), "This number isn't in your CV");
            }
        }
        return part;
    }

    private void checkQualification(TailorResponse.Part part) {
        // Punctuation separates details, such as a grade, which the CV may give in another order.
        var withoutHonours = cvQualifications.replace(" hons ", " ");
        for (var detail : part.tailored().split("[,;:()|–—]| - ")) {
            var wanted = qualifications(detail);
            if (!contains(cvQualifications, wanted) && !contains(withoutHonours, wanted)) {
                flag(part, detail.strip(), "This qualification isn't in your CV");
            }
        }
    }

    /** Catches a qualification added to an ordinary line. */
    private void checkQualificationWords(TailorResponse.Part part) {
        var tailored = qualifications(part.tailored());
        for (var word : QUALIFICATION_WORDS) {
            var padded = " " + word + " ";
            if (tailored.contains(padded) && !cvQualifications.contains(padded)) {
                flag(part, word, "This qualification isn't in your CV");
            }
        }
    }

    private void flag(TailorResponse.Part part, String claim, String reason) {
        flags.add(new TailorResponse.Flag(part.id(), asWritten(claim, part.tailored()), reason));
    }

    /**
     * The claim as the tailored text writes it, such as "10,000" for "10000", so that the page can find
     * and highlight it. The checks read simplified text, which has lost its capitals and commas.
     */
    private static String asWritten(String claim, String tailored) {
        var pattern = new StringBuilder("(?<![\\p{L}\\d])");
        for (char c : claim.toCharArray()) {
            pattern.append(switch (c) {
                case ' ' -> "[\\s\\u00a0]+";
                case '\'' -> "['‘’]";
                case '"' -> "[\"“”]";
                default -> Pattern.quote(String.valueOf(c));
            });
            if (Character.isDigit(c)) {
                pattern.append("(?:,(?=\\d{3}(?!\\d)))?");
            } else if (Character.isLetter(c)) {
                pattern.append("(?:\\.(?=\\p{L}))?"); // M.Sc
            }
        }
        var match = Pattern.compile(pattern.toString(), Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE)
                .matcher(tailored);
        return match.find() ? match.group() : claim;
    }

    /** True if the CV contains this wording as whole words. An empty original counts as missing. */
    private boolean isQuoteFromCv(String original) {
        var wanted = simplify(original);
        if (wanted.isEmpty()) {
            return false;
        }
        for (int at = cvText.indexOf(wanted); at >= 0; at = cvText.indexOf(wanted, at + 1)) {
            int end = at + wanted.length();
            if ((at == 0 || !Character.isLetterOrDigit(cvText.charAt(at - 1)))
                    && (end == cvText.length() || !Character.isLetterOrDigit(cvText.charAt(end)))) {
                return true;
            }
        }
        return false;
    }

    private static String simplify(String text) {
        return text.toLowerCase(Locale.ROOT)
                .replace('‘', '\'')
                .replace('’', '\'')
                .replace('“', '"')
                .replace('”', '"')
                .replaceAll("[\\s\\u00a0]+", " ")
                .strip();
    }

    private static Facts facts(String text) {
        List<Date> dates = new ArrayList<>();
        var rest = text.replaceAll("(?<=\\d),(?=\\d{3}(?!\\d))", ""); // 10,000 -> 10000
        rest = take(rest, ISO_DATE, m -> dates.add(new Date(year(m.group(1)), Integer.parseInt(m.group(2)), m.group())));
        rest = take(rest, NUMERIC_DATE,
                m -> dates.add(new Date(year(m.group(2)), Integer.parseInt(m.group(1)), m.group())));
        rest = take(rest, RANGE_START,
                m -> dates.add(new Date(year(m.group(3)), month(m.group(1)), m.group() + " " + m.group(3))));
        rest = take(rest, NAMED_DATE, m -> dates.add(new Date(year(m.group(2)), month(m.group(1)), m.group())));
        rest = take(rest, LONE_YEAR, m -> dates.add(new Date(year(m.group(1)), 0, m.group())));

        var numbers = NUMBER.matcher(rest).results()
                .map(m -> new Number(value(m), m.group()))
                .toList();
        return new Facts(dates, numbers);
    }

    private static BigDecimal value(MatchResult number) {
        var value = unscaled(number);
        var scale = number.group("scale");
        return scale == null ? value : value.movePointRight(switch (scale.charAt(0)) {
            case 'k', 't' -> 3;
            case 'm' -> 6;
            default -> 9;
        });
    }

    private static BigDecimal unscaled(MatchResult number) {
        var tens = number.group("tens");
        if (tens != null) {
            var unit = number.group("unit");
            return BigDecimal.valueOf(20 + 10 * TENS.indexOf(tens) + (unit == null ? 0 : UNITS.indexOf(unit) + 1));
        }
        var word = number.group("word");
        return word != null
                ? BigDecimal.valueOf(UNITS.indexOf(word) + 1)
                : new BigDecimal(number.group("digits"));
    }

    /** Passes each match to the consumer and removes it, so that no later pattern reads it again. */
    private static String take(String text, Pattern pattern, Consumer<MatchResult> consumer) {
        return pattern.matcher(text).replaceAll(match -> {
            consumer.accept(match);
            return " ";
        });
    }

    private static int year(String year) {
        if (year.startsWith("'")) {
            int lastTwo = Integer.parseInt(year.substring(1));
            return lastTwo < 50 ? 2000 + lastTwo : 1900 + lastTwo;
        }
        return Integer.parseInt(year);
    }

    private static int month(String name) {
        return "janfebmaraprmayjunjulaugsepoctnovdec".indexOf(name.substring(0, 3)) / 3 + 1;
    }

    /** Words only, padded with spaces so that a phrase matches whole words. */
    private static String words(String text) {
        return " " + simplify(text).replaceAll("[.']", "").replace("&", " and ")
                .replaceAll("[^\\p{L}\\p{N}]+", " ").strip() + " ";
    }

    /** Employer names, without the company type, which is often left off. */
    private static String names(String text) {
        return words(text).replaceAll("(?<= )(ltd|limited|plc|inc|llc) ", "");
    }

    private static String qualifications(String text) {
        return words(text)
                .replace(" bachelor of science ", " bsc ")
                .replace(" master of science ", " msc ")
                .replace(" bachelor of arts ", " ba ")
                .replace(" master of arts ", " ma ")
                .replace(" bachelor of engineering ", " beng ")
                .replace(" master of engineering ", " meng ")
                .replace(" master of business administration ", " mba ")
                .replace(" doctor of philosophy ", " phd ")
                .replace(" honours ", " hons ")
                .replaceAll("(?<= )(degree|in) ", "");
    }

    private static boolean contains(String haystack, String phrase) {
        return phrase.isBlank() || haystack.contains(phrase);
    }
}
