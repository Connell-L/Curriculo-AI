# Curriculo-AI

Curriculo-AI tailors your CV to a job advert using AI.

## Status

Early development. So far there is a React page and a Spring Boot backend with a health check and a `POST /api/tailor` endpoint. No AI is connected yet: it runs in fake mode, which returns your CV unchanged.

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

To see how failures look, set `AI_FAKE_SCENARIO` to `slow`, `false-claim`, `invalid-json`, `provider-error` or `budget-spent`:

```bash
AI_FAKE_SCENARIO=false-claim ./mvnw spring-boot:run
```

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
