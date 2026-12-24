# Curriculo-AI

Curriculo-AI tailors your CV to a job advert using AI.

## Status

Early development. So far there is a React page and a Spring Boot backend with a health check and a `POST /api/tailor` endpoint. By default it runs in fake mode, which returns your CV unchanged. Live and record modes call OpenRouter, but haven't had a real run yet, so there are no saved responses to replay.

## Run it

You need Java 21. No API key is needed.

```bash
./mvnw spring-boot:run
```

Then, in another terminal:

```bash
curl http://localhost:8080/api/health   # {"status":"ok"}
curl http://localhost:8080/api/tailor -H 'Content-Type: application/json' \
  -d '{"cv": "Helped maintain Java services", "advert": "Java developer"}'
```

The [response format](docs/architecture.md#api) is described in the plan.

For the web page, you also need Node.js 22.12 or later. With the backend running:

```bash
cd web
npm install
npm run dev
```

Then open the address it prints, usually http://localhost:5173.

To see how failures look, set `AI_FAKE_SCENARIO` to `slow`, `false-claim`, `invalid-json`, `provider-error`, `budget-spent` or `check-failed`:

```bash
AI_FAKE_SCENARIO=false-claim ./mvnw spring-boot:run
```

## Live mode

Live mode sends the CV and advert to [OpenRouter](https://openrouter.ai) and costs money. Use a dev key with its own small spending limit, and made-up CVs while developing.

```bash
AI_MODE=live OPENROUTER_API_KEY=... ./mvnw spring-boot:run
```

| Setting | Default | What it does |
|---|---|---|
| `AI_MODEL` | `anthropic/claude-haiku-5.5` | The OpenRouter model ID |
| `AI_CHECK_MODEL` | `anthropic/claude-haiku-5.5` | The model for the claim check |
| `AI_MAX_OUTPUT_TOKENS` | `12000` | Output token cap for each call, thinking included |
| `AI_TIMEOUT` | `90s` | Longest wait for each call |

Each call logs the model, status, tokens, cost and time, never the CV or advert. Each request makes two calls: one tailors the CV and one checks it for exaggerated claims. A failed call or invalid reply is retried once, so one request makes four paid calls at most. If the check still fails, the CV is returned marked as only partly checked. The prompts are in [`src/main/resources/prompts`](src/main/resources/prompts).

## Record and replay

Record mode is live mode that also saves each reply in [`recordings`](recordings). Replay mode returns the saved reply with no network call, key or cost.

```bash
AI_MODE=record OPENROUTER_API_KEY=... ./mvnw spring-boot:run
AI_MODE=replay ./mvnw spring-boot:run
```

A saved reply is used only for the same model, prompt version, CV and advert, character for character; otherwise the request fails and says so. Recording the same request again replaces the reply. `AI_RECORDINGS_DIR` changes the folder.

**Only made-up CVs may be committed.** Each recording holds the CV and advert, and this repository is public. Never use record mode with a real CV. The recording in `src/test/resources` is made up by hand for the tests, not a real reply.

## Test harness

Compares models and prompts on made-up CVs. This prints the estimated cost and runs nothing:

```bash
./mvnw spring-boot:test-run -Dspring-boot.run.main-class=dev.connell.curriculo.Harness
```

A real run costs money and needs `--confirm`; see [running it](docs/architecture.md#running-it).

## Deployment

- **Backend:** Render, from [`render.yaml`](render.yaml) and the [`Dockerfile`](Dockerfile), in fake mode.
- **Page:** GitHub Pages, from the **Deploy page** workflow, which is run by hand. It needs the repository variable `VITE_API_URL`: the backend's address.

Browsers may call the backend from one other origin only, set by `ALLOWED_ORIGIN` (default `https://connell-l.github.io`). `npm run dev` needs no setting.

## Test it

```bash
./mvnw verify
cd web && npm ci && npm test && npm run build
```

GitHub Actions runs the same commands on every pull request.

On Windows, use `mvnw.cmd` in place of `./mvnw`.

## The idea

1. You provide your CV and the job advert you want to apply for.
2. AI compares the two.
3. You get back a version of your CV tailored to that job.

## Plan

See the [architecture and cost plan](docs/architecture.md) for the proposed design, local dev mode, test harness and running costs.

## Licence

Released under the [MIT License](LICENSE).
