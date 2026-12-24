package dev.connell.curriculo;

/**
 * The prompts the app uses, each a file in {@code resources/prompts}. Live and replay mode share these, as
 * recordings are found by version.
 *
 * <p>A prompt that has been recorded or compared must not change: add a new file, such as
 * {@code tailor-v2.txt}, and name it here. Once a prompt has been recorded or compared, pin it in
 * {@code PromptVersionsTest}.
 */
final class PromptVersions {

    static final String TAILOR = "tailor-v1";
    static final String CHECK = "check-v1";

    private PromptVersions() {}
}
