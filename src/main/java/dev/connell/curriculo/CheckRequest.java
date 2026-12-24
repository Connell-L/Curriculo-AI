package dev.connell.curriculo;

import java.util.List;

/** What the AI claim check reads: the original CV and the parts that tailoring reworded. */
public record CheckRequest(String cv, List<TailorResponse.Part> parts) {
}
