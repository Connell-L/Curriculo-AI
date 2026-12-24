package dev.connell.curriculo;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;

/**
 * Placeholder until the AI is connected: returns each line of the CV unchanged, and reports
 * no matches, gaps or AI check.
 */
@Service
public class CvTailor {

    public TailorResponse tailor(TailorRequest request) {
        List<TailorResponse.Part> parts = new ArrayList<>();
        request.cv().lines()
                .map(String::strip)
                .filter(line -> !line.isEmpty())
                .forEach(line -> parts.add(new TailorResponse.Part("p" + (parts.size() + 1), line, line)));
        var entry = new TailorResponse.Entry(null, null, null, parts);
        var section = new TailorResponse.Section("CV", List.of(entry));
        return new TailorResponse(List.of(section), List.of(), List.of(), List.of(), false);
    }
}
