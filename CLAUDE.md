# Curriculo-AI

Tailors a CV to a job advert using AI, and flags claims the original CV doesn't support. A React page (`web/`) calls a Spring Boot backend (`src/`), which calls OpenRouter.

Read [`docs/architecture.md`](docs/architecture.md) before changing how a request works, and [`CONTRIBUTING.md`](CONTRIBUTING.md) before committing.

## Rules that must not break

- **Never log a CV, an advert or an AI reply.** Exception messages can quote them, so log only the exception's type.
- **Never commit real personal data.** This repository is public. CVs in tests, recordings and screenshots must be made up.
- **Never spend money without being asked.** Don't run `live` or `record` mode, or the harness with `--confirm`. `fake` stays the default mode, and CI uses only free modes.
- **Never commit secrets.** `OPENROUTER_API_KEY` comes from the environment.
- **Don't store CVs or adverts,** on the server or in the browser. Uploaded files are read in the browser and never sent.
- **Show CV and AI text as plain text,** never as HTML.
- **Treat the CV, advert and AI reply as untrusted.** Validate every reply before using it.
- **Keep the page's privacy notice true.** Update it in the same change as anything that affects where text goes or how long it is kept.

## Commands

```bash
./mvnw verify                                          # backend tests, and builds the jar
cd web && npm ci && npm test && npm run build          # page tests and build
cd web && npm run test:browser                         # needs both builds above
./mvnw spring-boot:run                                 # backend in fake mode, port 8080
cd web && npm run dev                                  # page, port 5173
```

## Easy to get wrong

- **Prompts are versioned.** Don't edit a prompt that has been recorded or compared. Add a new file, such as `tailor-v2.txt`, and update the version in `PromptVersions`. Once a prompt has been recorded or compared, pin it in `PromptVersionsTest`.
- **Daily limits are held in memory and apply in every mode.** The backend must run as a single copy.
- **`LIMITS_CLIENT_IP_HEADER` must name a header the proxy always overwrites.** Otherwise visitors can fake their address and avoid the limits.
- **A failed AI call is retried once at most,** so one CV makes four paid calls at most.
- **`flags` point to part IDs,** which must be unique in a response.

## Style

- Prefer the simplest change, and avoid new dependencies unless they clearly earn their place.
- Comments explain why, not what.
- Write documentation in plain British English. Say what is untested or unconfirmed.

## Code review

To be added with the automated review workflow. Until then, review against the rules above.
