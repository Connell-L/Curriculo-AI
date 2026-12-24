# Curriculo-AI

Curriculo-AI tailors your CV to a job advert using AI.

**The demo isn't live yet.** It will be at https://connell-l.github.io/Curriculo-AI/, first in fake mode, where no AI is called and your CV comes back unchanged. Until then, you can [run it](#run-it) yourself.

It flags claims that your original CV doesn't support. It won't catch them all, so read the result before you use it. It also lists the lines of your CV that it [left out](docs/architecture.md#what-counts-as-used).

![The form, with a box for the CV, a button to fill it in from a Word or PDF file, and a box for the job advert](docs/images/form.png)

![The result. A claim, "Led the development", is flagged beside the original wording, "Helped maintain", with a choice of which to use](docs/images/result.png)

The CV, the advert and the AI's reply in these screenshots are made up.

## Status

Early development. So far there is a React page, which can read Word and PDF files, and a Spring Boot backend with a health check and a `POST /api/tailor` endpoint. By default it runs in fake mode, which returns your CV unchanged. Live and record modes call OpenRouter, but haven't had a real run yet, so there are no saved responses to replay.

## Run it

You need Java 21. No API key is needed.

```bash
./mvnw spring-boot:run
```

Then, in another terminal:

```bash
curl http://localhost:8080/api/health   # {"status":"ok","ai":"fake","limits":{...}}
curl http://localhost:8080/api/tailor -H 'Content-Type: application/json' \
  -d '{"cv": "Helped maintain Java services", "advert": "Java developer"}'
```

The [response format](docs/architecture.md#api) is described in the plan.

For the web page, you also need Node.js 22.13 or later. With the backend running:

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

To see what each run used, set `AI_RUN_DETAILS=true`. The page then shows the mode, and the model, tokens, time and cost of every AI call, including retries. It is off by default, and the public page can't show it: its backend is at a different address, so the browser won't let the page read the details.

```bash
AI_RUN_DETAILS=true ./mvnw spring-boot:run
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
| `AI_TIME_LIMIT` | `110s` | Longest for one whole request, both calls and any retries. It applies in every mode; see [time limits](docs/architecture.md#time-limits) |

Each call logs the model, status, tokens, cost and time, never the CV or advert. Each request makes up to two calls: one tailors the CV, and one checks it for exaggerated claims, unless nothing was reworded or moved to another job. A call is retried once, at once, if it times out, can't connect, gets a server error or returns an invalid or empty reply, so one request makes four paid calls at most. Other errors, such as a wrong key, an unknown model or a rate limit, aren't retried, and nor is a reply cut off at `AI_MAX_OUTPUT_TOKENS`. If the check still fails, the CV is returned marked as only partly checked. The prompts are in [`src/main/resources/prompts`](src/main/resources/prompts).

## Limits

| Setting | Default | What it does |
|---|---|---|
| `LIMITS_VISITOR_CVS_PER_DAY` | `3` | CVs for each visitor each day, then a 429 |
| `LIMITS_DAILY_USD` | `0.25` | Once OpenRouter has reported this much spent in a day, a 503 |
| `LIMITS_DAILY_CVS` | `80` | CVs from everyone each day, then a 503, in case no cost is reported |
| `LIMITS_CLIENT_IP_HEADER` | empty | The header a proxy puts the visitor's address in; `render.yaml` sets `CF-Connecting-IP` |

The page reads the visitor limit, and the longest CV and advert, from `GET /api/health`, so changing `LIMITS_VISITOR_CVS_PER_DAY` changes what it says. If the backend can't be reached, or is too old to send them, the page states no numbers and leaves the length checks to the backend.

A request body over 200,000 bytes gets a 413, and doesn't count as a CV. The longest CV and advert allowed stay well under this. The server reads no more than that into memory, though it may receive and throw away some of the rest, or close the connection on a much bigger body. This hasn't been tried behind Render's proxy.

The daily limits are below. A day is a UTC day, and these apply in every mode. They are a backstop, not the safety net, which is the limit on the OpenRouter key:

- Counts are held in memory, so they start again whenever the app restarts, redeploys or sleeps.
- Spending is checked before a CV is started, so CVs already running can take it past the limit.
- A call that times out or reports no cost adds nothing to the spending, though it may be charged.
- A visitor who changes address gets a new count, and people who share an address share one. IPv6 addresses are counted by their `/64`.
- Failed runs count towards a visitor's limit. Refused input (a 400 or 413) doesn't.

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

- **Backend:** Render, from [`render.yaml`](render.yaml) and the [`Dockerfile`](Dockerfile), in fake mode. It is set to deploy a commit only once its [CI checks pass](https://render.com/docs/deploys), which hasn't been tried on a real deployment. A service not created from the file needs *After CI Checks Pass* choosing in Render's dashboard.
- **Page:** GitHub Pages, from the **Deploy page** workflow, which is run by hand. It needs the repository variable `VITE_API_URL`: the backend's address. The build writes that address into the page's [content security policy](docs/architecture.md#privacy-and-security), so run the workflow again if it changes.

Browsers may call the backend from one other origin only, set by `ALLOWED_ORIGIN` (default `https://connell-l.github.io`). `npm run dev` needs no setting.

## Test it

```bash
./mvnw verify
cd web && npm ci && npm test && npm run build
```

Then the browser tests, which open the built page in Chromium with the real backend. They use fake and replay modes, and live mode with a stand-in for OpenRouter, so they cost nothing:

```bash
npx playwright install chromium   # once
npm run test:browser
```

GitHub Actions runs the same commands on every pull request. [Dependabot](.github/dependabot.yml) checks for dependency updates each week.

On Windows, use `mvnw.cmd` in place of `./mvnw`.

## Going live

Do these in order. The demo stays in fake mode until step 8.

1. In [OpenRouter's credits settings](https://openrouter.ai/settings/credits), check that automatic top-up is **off**.
2. In [OpenRouter's keys](https://openrouter.ai/settings/keys), create a key used only by the public demo, with a **$5** limit that resets **monthly**.
3. Also try to add a daily budget of **$0.25** for that key, as a [guardrail](https://openrouter.ai/docs/guides/features/guardrails) (unconfirmed whether a personal account can). If it can't, the app's own limits are the only daily cap.
4. Check that `anthropic/claude-haiku-5.5` has a provider on the [zero data retention list](https://openrouter.ai/api/v1/endpoints/zdr). If it has none, every live request will fail: don't go live until you have chosen a model that does. In OpenRouter's [privacy settings](https://openrouter.ai/settings/privacy), choose **ZDR only**: otherwise it can still use endpoints that [keep text to prevent abuse](https://openrouter.ai/docs/guides/privacy/provider-logging). Then check that a live request still works.
5. Merge the pull request that added these limits, and wait for Render to deploy. In Render's dashboard, check the service has `AI_MODE=fake` and `LIMITS_CLIENT_IP_HEADER=CF-Connecting-IP`.
6. Check the visitor limit behind Render's proxy. This costs nothing in fake mode. Run it with your service's address:

   ```bash
   for i in 1 2 3 4 5; do
     curl -s -o /dev/null -w '%{http_code}\n' https://YOUR-SERVICE.onrender.com/api/tailor \
       -H 'Content-Type: application/json' -H "X-Forwarded-For: 198.51.100.$i" \
       -d '{"cv": "Made-up CV", "advert": "Made-up advert"}'
   done
   ```

   Expect `200` three times, then `429` twice. Then restart the service and run it again, replacing the `X-Forwarded-For` header with `-H "CF-Connecting-IP: 198.51.100.$i"`: you should never get more than three `200`s (a rejection by the proxy is fine). Then, from a different network such as your phone's, one request should get `200`. If any of this differs, don't go live.
7. In Render's dashboard, add `OPENROUTER_API_KEY` with the key from step 2. Never commit it.
8. Change `AI_MODE` to `live` in [`render.yaml`](render.yaml), merge it, and check Render shows `live` (if the service wasn't created from the file, change it in the dashboard).
9. Run **Deploy page** from the repository's Actions tab, if you haven't since step 5. It needs GitHub Pages set to deploy from Actions, and the `VITE_API_URL` variable (see [deployment](#deployment)).
10. Open the demo, check the notice says your text goes to OpenRouter, and tailor one made-up CV. Check its cost in OpenRouter's [activity](https://openrouter.ai/activity), and that the Render log line shows a number for `cost_usd`, not `?`. If it shows `?`, the app's $0.25 cap isn't working.
11. At the top of this README, link to the demo and say that it uses AI.

To switch back, set `AI_MODE` to `fake` again, or disable the key in OpenRouter.

## The idea

1. You paste your CV, or choose or drop a Word or PDF file, and paste the job advert you want to apply for. The file is read in your browser and never sent; only the text is, when you submit.
2. AI compares the two.
3. You get back a version of your CV tailored to that job, to copy as text or save as a PDF from your browser's print window.

## Plan

See the [architecture and cost plan](docs/architecture.md) for the proposed design, local dev mode, test harness and running costs.

## Licence

Released under the [MIT License](LICENSE).
