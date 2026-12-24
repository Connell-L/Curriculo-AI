package dev.connell.curriculo;

import java.util.List;

/** The AI claim check's reply. */
record CheckReply(List<TailorResponse.Flag> flags) {

    CheckReply {
        flags = List.copyOf(flags);
    }
}
