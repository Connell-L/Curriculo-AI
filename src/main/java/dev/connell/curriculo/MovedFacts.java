package dev.connell.curriculo;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Finds parts that the CV has under one job or course, and the reply puts under another. Where each job
 * starts is worked out from the CV's own layout, as the reply may leave a job out. A CV is free text, so
 * this is a guess, and a part is only reported if every place the CV has it is under another job. See
 * "Facts moved between jobs" in docs/architecture.md for what it misses.
 */
final class MovedFacts {

    private static final String MONTH = "(?:jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may|june?|july?"
            + "|aug(?:ust)?|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)(?![a-z])\\.?";
    private static final String DATE = "(?<![\\p{L}\\d])(?:(?:\\d{1,2}(?:st|nd|rd|th)?\\s+)?" + MONTH
            + ",?\\s*(?:(?:19|20)\\d\\d|'\\d\\d)|(?:\\d{1,2}[/.-]){1,2}(?:19|20)\\d\\d"
            + "|(?:19|20)\\d\\d(?:-(?:0[1-9]|1[0-2]))?)(?!\\d)";
    /** A date or a range of dates. The end of a range is in group 1. */
    private static final Pattern DATES = Pattern.compile("(?:(?<![a-z])" + MONTH + "(?=\\s*(?:-|–|—|to)\\s*"
            + MONTH + ")|" + DATE + ")(?:\\s*(?:-|–|—|to|until)\\s*(" + DATE
            + "|present|current|now|to date|\\d\\d(?!\\d))|\\s+(onwards))?");
    /** Words that show a date is part of a sentence, such as "moved offices in 2019". */
    private static final Pattern IN_A_SENTENCE = Pattern.compile("(?<![a-z])(?:from|in|between|during|of)\\s+$");

    /** Headings of sections that draw on any job, such as a profile or a list of skills. */
    private static final Set<String> GENERAL_HEADINGS = Set.of(
            "about me", "achievements", "contact", "contact details", "hobbies", "hobbies and interests",
            "interests", "key skills", "languages", "objective", "personal profile", "personal statement",
            "profile", "references", "skills", "summary", "technical skills");
    /** Headings under which a single date is enough to start a new entry. */
    private static final Set<String> COURSE_HEADINGS = Set.of(
            "certificates", "certifications", "education", "education and training", "qualifications",
            "training");

    /** A job title and an employer may be on lines of their own above the dates. */
    private static final int MOST_LINES_ABOVE_DATES = 2;
    private static final int MOST_WORDS_IN_A_DATE_LINE = 12;

    private static final class Line {
        final List<String> words;
        final boolean bulleted;
        /** The jobs or courses that the line may belong to. */
        final Set<Integer> jobs = new HashSet<>();
        /** True if the line may belong to any job, or the layout doesn't say. */
        boolean anywhere;

        Line(String text) {
            var marker = LeftOut.MARKER.matcher(text);
            bulleted = marker.find();
            words = LeftOut.words(bulleted ? text.substring(marker.end()) : text);
        }

        boolean blank() {
            return words.isEmpty();
        }
    }

    /** The dates on a line that starts a job or course. */
    private record Header(int line, boolean datesOnly, int from, int to) {
        boolean covers(Header other) {
            return from < to && from <= other.from && other.to <= to;
        }
    }

    private final List<String> text;
    private final List<Line> lines;
    private int jobCount;

    private MovedFacts(String cv) {
        text = cv.lines().toList();
        lines = text.stream().map(Line::new).toList();

        int start = 0;
        String heading = null;
        for (int i = 0; i <= lines.size(); i++) {
            var next = i < lines.size() ? String.join(" ", lines.get(i).words) : null;
            // "Achievements" below a job's dates is usually part of that job, not a section of its own.
            boolean underAJob = "achievements".equals(next) && hasDates(start, i);
            if (next == null || LeftOut.HEADINGS.contains(next) && !underAJob) {
                section(start, i, heading);
                start = i + 1;
                heading = next;
            }
        }
    }

    /**
     * The IDs of the moved parts. An entry's job is where the CV has its employer, or failing that its
     * qualification or dates. Expects sections in which made-up originals are blank.
     */
    static Set<String> partIds(String cv, List<TailorResponse.Section> sections) {
        var facts = new MovedFacts(cv);
        var moved = new HashSet<String>();
        sections.stream().flatMap(section -> section.entries().stream()).forEach(entry -> {
            var job = Stream.of(entry.employer(), entry.qualification(), entry.dates())
                    .filter(part -> part != null)
                    .map(facts::jobsOf)
                    .filter(jobs -> !jobs.isEmpty())
                    .findFirst()
                    .orElse(Set.of());
            if (job.isEmpty()) {
                return;
            }
            TailorResponse.parts(List.of(new TailorResponse.Section("", List.of(entry))))
                    .filter(part -> {
                        var places = facts.places(part);
                        return !places.isEmpty() && places.stream().allMatch(line -> !line.anywhere
                                && !line.jobs.isEmpty()) && places.stream()
                                        .allMatch(line -> Collections.disjoint(line.jobs, job));
                    })
                    .forEach(part -> moved.add(part.id()));
        });
        return moved;
    }

    private Set<Integer> jobsOf(TailorResponse.Part part) {
        var jobs = new HashSet<Integer>();
        places(part).forEach(line -> jobs.addAll(line.jobs));
        return jobs;
    }

    /** Every line that holds some of this part's original wording, wherever that wording appears. */
    private List<Line> places(TailorResponse.Part part) {
        var wanted = part.original().lines()
                .flatMap(line -> LeftOut.words(LeftOut.MARKER.matcher(line).replaceFirst("")).stream())
                .toList();
        if (wanted.isEmpty()) {
            return List.of();
        }
        var words = lines.stream().flatMap(line -> line.words.stream()).toList();
        var lineOf = lines.stream().flatMap(line -> Collections.nCopies(line.words.size(), line).stream()).toList();
        return IntStream.rangeClosed(0, words.size() - wanted.size())
                .filter(at -> words.subList(at, at + wanted.size()).equals(wanted))
                .boxed()
                .flatMap(at -> lineOf.subList(at, at + wanted.size()).stream())
                .distinct()
                .toList();
    }

    private boolean hasDates(int start, int end) {
        return IntStream.range(start, end).anyMatch(i -> header(i, false) != null);
    }

    /** Shares the lines from one heading to the next between the jobs found there. */
    private void section(int start, int end, String heading) {
        if (heading != null && GENERAL_HEADINGS.contains(heading)) {
            lines.subList(start, end).forEach(line -> line.anywhere = true);
            return;
        }
        boolean courses = heading != null && COURSE_HEADINGS.contains(heading);
        var headers = new ArrayList<Header>();
        for (int i = start; i < end; i++) {
            var header = header(i, courses);
            if (header != null) {
                headers.add(header);
            }
        }
        if (headers.isEmpty()) {
            lines.subList(start, end).forEach(line -> line.anywhere = true);
            return;
        }

        // How the CV lays out its first job says how many lines to expect above the dates of later ones.
        var first = headers.getFirst();
        int above = linesAbove(first.line(), start);
        boolean clear = heading != null || isBlank(first.line() - above - 1);
        int firstAbove = clear ? above : first.datesOnly() ? Math.min(above, 1) : 0;
        int expected = heading != null ? above : MOST_LINES_ABOVE_DATES;

        // The lines above each header's dates that may be its own, and how many of them surely are.
        var zones = new int[headers.size()];
        var certain = new int[headers.size()];
        var jobs = new int[headers.size()];
        jobs[0] = jobCount++;
        zones[0] = above;
        var lead = first;
        for (int i = 1; i < headers.size(); i++) {
            var header = headers.get(i);
            int previous = headers.get(i - 1).line();
            int found = linesAbove(header.line(), previous + 1);
            int top = header.line() - found;
            // A blank line above them sets these lines apart, unless it only follows the last dates.
            boolean apart = found > 0 && isBlank(top - 1) && top - 1 > previous + 1;
            zones[i] = apart ? found : Math.min(found, expected);

            boolean bulletAbove = found > 0 && lines.get(top - 1).bulleted;
            certain[i] = apart || bulletAbove ? zones[i] : header.datesOnly() ? Math.min(zones[i], 1) : 0;
            // A job with fewer lines of its own than the first is taken to be another role there.
            if (certain[i] < firstAbove || lead.covers(header)) {
                jobs[i] = jobs[i - 1];
            } else {
                jobs[i] = jobCount++;
                lead = header;
            }
        }

        // Lines that don't fit above the first dates, such as a name, may belong to anything.
        for (int i = start; i < first.line() - zones[0]; i++) {
            lines.get(i).anywhere = true;
        }
        for (int i = 0; i < headers.size(); i++) {
            int line = headers.get(i).line();
            lines.get(line).jobs.add(jobs[i]);
            for (int up = line - zones[i]; up < line; up++) {
                lines.get(up).jobs.add(jobs[i]);
                if (i == 0 && heading == null) {
                    lines.get(up).anywhere = true;
                }
            }
            boolean last = i == headers.size() - 1;
            int stop = last ? end : headers.get(i + 1).line();
            // A line above the next dates may still be the end of this job, unless it is surely theirs.
            int ownEnd = last ? end : stop - certain[i + 1];
            boolean body = false;
            boolean afterBody = false;
            for (int below = line + 1; below < stop; below++) {
                if (lines.get(below).blank()) {
                    afterBody = last && body;
                    continue;
                }
                body = true;
                if (below < ownEnd) {
                    lines.get(below).jobs.add(jobs[i]);
                }
                // A later paragraph at the end may be something else, under a heading not listed here.
                lines.get(below).anywhere |= afterBody;
            }
        }
    }

    /** The number of lines straight above the dates that could be a job title or an employer. */
    private int linesAbove(int dates, int start) {
        int count = 0;
        while (count < MOST_LINES_ABOVE_DATES && dates - count - 1 >= start) {
            var line = lines.get(dates - count - 1);
            if (line.blank() || line.bulleted || text.get(dates - count - 1).strip().endsWith(".")) {
                break;
            }
            count++;
        }
        return count;
    }

    private boolean isBlank(int line) {
        return line < 0 || lines.get(line).blank();
    }

    /**
     * The dates that make this line the start of a job or course, or null. The dates must open or close the
     * line. A job needs a range, as a single date is too common in other lines.
     */
    private Header header(int index, boolean courses) {
        var line = lines.get(index);
        var raw = text.get(index).toLowerCase(Locale.ROOT).strip();
        if (line.bulleted || raw.endsWith(".") || line.words.size() > MOST_WORDS_IN_A_DATE_LINE) {
            return null;
        }
        var dates = DATES.matcher(raw);
        while (dates.find()) {
            var before = raw.substring(0, dates.start());
            var after = raw.substring(dates.end());
            boolean datesOnly = !hasWords(before) && !hasWords(after);
            boolean opens = !hasWords(before);
            boolean closes = !hasWords(after) && !IN_A_SENTENCE.matcher(before).find();
            boolean range = dates.group(1) != null || dates.group(2) != null || before.endsWith("since ");
            boolean setApart = before.matches("(?s).*(?:[,|(:–—-]\\s*|\\s\\s|\\t)");
            if (datesOnly || range && (opens || closes) || courses && closes && setApart) {
                var years = Pattern.compile("(?:19|20)\\d\\d").matcher(dates.group()).results()
                        .mapToInt(year -> Integer.parseInt(year.group()))
                        .toArray();
                if (years.length == 0) {
                    continue;
                }
                boolean ongoing = before.endsWith("since ") || dates.group(2) != null
                        || dates.group(1) != null && dates.group(1).matches("present|current|now|to date");
                return new Header(index, datesOnly, Arrays.stream(years).min().getAsInt(),
                        ongoing ? Integer.MAX_VALUE : Arrays.stream(years).max().getAsInt());
            }
        }
        return null;
    }

    private static boolean hasWords(String text) {
        return text.codePoints().anyMatch(Character::isLetterOrDigit);
    }
}
