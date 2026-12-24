# Contributing

Thanks for your interest. The project is in early development, so please open an issue before starting anything large.

## Set up

You need Java 21 and Node.js 22.13 or later. No API key is needed. See [Run it](README.md#run-it) in the README.

The limit of 3 CVs a day applies on your computer too. To raise it:

```bash
LIMITS_VISITOR_CVS_PER_DAY=1000 LIMITS_DAILY_CVS=1000 ./mvnw spring-boot:run
```

## Make a change

1. Create a branch from `master`.
2. Keep the change to one purpose, and add or update tests for it.
3. Update the README or [plan](docs/architecture.md) if behaviour or settings change.
4. Run the checks below.
5. Open a pull request into `master`.

## Checks

```bash
./mvnw verify
cd web
npm ci && npm test && npm run build
npx playwright install chromium   # once
npm run test:browser
```

GitHub Actions runs the same checks on every pull request. They are free and never call a real AI.

## Privacy and cost

- **Use made-up CVs only,** in tests, recordings, screenshots, issues and pull requests. This repository is public.
- **Never log or store CVs or adverts.**
- **Never commit an API key.**
- **`live` and `record` modes and the test harness cost money.** You need your own OpenRouter key, with a small spending limit.

## Commits and pull requests

- Start commit messages with a verb, such as "Add Word upload".
- In the pull request, say what changed, why, and what you tested. Say what you didn't test too.
- AI tools are welcome. Read and test what they produce, as you are responsible for it.

## Reviews

To be added with the automated review workflow. For now, the maintainer reviews every pull request.

## Report a problem

[Open an issue](https://github.com/Connell-L/Curriculo-AI/issues) with the steps to repeat it, and leave out personal details. For a security problem, don't post the details publicly: open an issue asking for a private way to share them.

## Licence

Contributions are released under the [MIT License](LICENSE).
