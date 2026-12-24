package dev.connell.curriculo;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/**
 * Finds the lines of the CV that no part uses, so that the user is told what was left out. It compares
 * words only, so it takes no account of punctuation, spacing or case.
 */
final class LeftOut {

    /** Keeps the signs that tell C, C++ and C# apart. */
    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{M}\\p{N}]+[+#]*");
    /** A bullet or list number. Word and PDF files often give bullets as "o" or a private-use character. */
    private static final Pattern MARKER = Pattern.compile("^[\\s\\u00a0]*"
            + "(?:[-–—*•·‣◦▪▫■□●○➢✓\\p{Co}]+|o(?=[\\s\\u00a0])|\\(?\\d{1,2}[.)](?=[\\s\\u00a0]))[\\s\\u00a0]*");

    /** Common headings, as the AI often renames them, such as "Work history" to "Experience". */
    private static final Set<String> HEADINGS = Set.of(
            "about me", "achievements", "awards", "career history", "certificates", "certifications", "contact",
            "contact details", "education", "education and training", "employment", "employment history",
            "experience", "hobbies", "hobbies and interests", "interests", "key skills", "languages", "objective",
            "personal profile", "personal statement", "professional experience", "profile", "projects",
            "publications", "qualifications", "references", "skills", "summary", "technical skills", "training",
            "volunteering", "work experience", "work history");

    private record Line(String text, List<String> words) {}

    private LeftOut() {
    }

    /**
     * The unused lines, in the CV's order and without bullet markers. A line is used if the parts' original
     * wording covers at least half of its words. A heading isn't listed if its section is in the result.
     * Expects sections that {@link ClaimChecker} has checked, so that made-up originals are blank.
     */
    static List<String> lines(String cv, List<TailorResponse.Section> sections) {
        var lines = cv.lines()
                .map(line -> MARKER.matcher(line).replaceFirst("").strip())
                .map(line -> new Line(line, words(line)))
                .filter(line -> !line.words().isEmpty())
                .toList();
        var used = used(lines, originals(sections));

        var sectionNames = sections.stream()
                .map(section -> String.join(" ", words(section.heading())))
                .collect(Collectors.toSet());
        var names = lines.stream().map(line -> String.join(" ", line.words())).toList();
        var headings = names.stream()
                .map(name -> HEADINGS.contains(name) || sectionNames.contains(name))
                .toList();

        List<String> leftOut = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            boolean sectionKept = headings.get(i) && (sectionNames.contains(names.get(i))
                    || IntStream.range(i + 1, lines.size())
                            .takeWhile(next -> !headings.get(next))
                            .anyMatch(next -> used[next]));
            if (!used[i] && !sectionKept) {
                leftOut.add(lines.get(i).text());
            }
        }
        return leftOut;
    }

    /** The words of each part that the user will see, longest first. */
    private static List<List<String>> originals(List<TailorResponse.Section> sections) {
        return TailorResponse.parts(sections)
                // A part with nothing to show leaves its line out, whatever its original says.
                .filter(part -> !part.tailored().isBlank())
                .map(part -> part.original().lines()
                        .flatMap(line -> words(MARKER.matcher(line).replaceFirst("")).stream())
                        .toList())
                .filter(words -> !words.isEmpty())
                // So that a short original, such as "Java", goes where no longer one has been.
                .sorted(Comparator.comparingInt((List<String> words) -> words.size()).reversed())
                .toList();
    }

    /**
     * Gives each original one place in the CV, so that a line that appears twice needs two parts to use
     * both. It takes the place where it completes the most of a line, so that "Java" on a line of its own
     * is chosen over "Java" in a sentence. If two places are equal, the one on fewer lines is taken.
     */
    private static boolean[] used(List<Line> lines, List<List<String>> originals) {
        List<String> words = new ArrayList<>();
        List<Integer> lineOf = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            words.addAll(lines.get(i).words());
            lineOf.addAll(Collections.nCopies(lines.get(i).words().size(), i));
        }
        var covered = new boolean[words.size()];
        var coveredInLine = new int[lines.size()];

        for (var original : originals) {
            int best = -1;
            double bestShare = 0;
            int bestLines = 0;
            for (int start = 0; start <= words.size() - original.size(); start++) {
                int end = start + original.size();
                if (!words.subList(start, end).equals(original)) {
                    continue;
                }
                int gain = (int) IntStream.range(start, end).filter(word -> !covered[word]).count();
                if (gain == 0) {
                    continue;
                }
                var touched = IntStream.rangeClosed(lineOf.get(start), lineOf.get(end - 1)).toArray();
                double share = (double) (gain + IntStream.of(touched).map(line -> coveredInLine[line]).sum())
                        / IntStream.of(touched).map(line -> lines.get(line).words().size()).sum();
                if (share > bestShare || share == bestShare && touched.length < bestLines) {
                    best = start;
                    bestShare = share;
                    bestLines = touched.length;
                }
            }
            for (int word = best; best >= 0 && word < best + original.size(); word++) {
                if (!covered[word]) {
                    covered[word] = true;
                    coveredInLine[lineOf.get(word)]++;
                }
            }
        }

        var used = new boolean[lines.size()];
        for (int i = 0; i < used.length; i++) {
            used[i] = coveredInLine[i] * 2 >= lines.get(i).words().size();
        }
        return used;
    }

    private static List<String> words(String text) {
        return WORD.matcher(text.toLowerCase(Locale.ROOT).replace("&", " and "))
                .results()
                .map(MatchResult::group)
                .toList();
    }
}
