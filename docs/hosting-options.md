# Free local development and low-cost hosting

Researched on 24 December 2026. Prices are in US dollars, before tax.

## Recommendation

1. **Build locally for $0.** The app already does this in `fake` and `replay` modes.
2. **Buy $5 of OpenRouter credit** (about $5.80 with the fee) for the evals. One Haiku harness run is estimated at $0.19, so this covers all the early work.
3. **Host on what is already configured:** GitHub Pages for the page and Render's free service for the backend. Point a subdomain of your AWS domain at the page. Hosting is $0, plus $0.50 a month if you keep the domain's DNS in Route 53.
4. **If the slow wake-up bothers you, move the backend to Fly.io.** An always-on 512 MB machine is $3.69 a month, inside its $5 monthly allowance.
5. **Use AWS Lambda as a learning project**, then switch to it if you like it. See [Lambda options](lambda-options.md).

## 1. Local development

### What each way of working costs

| Way of working | Cost | Real AI? | Use it for |
|---|---|---|---|
| `fake` mode (default) | $0 | No | Page, API, error states, all tests |
| `replay` mode | $0 | Saved real replies | Realistic output, after one recording |
| A local model through Ollama | $0 | Yes, but weaker | Trying prompts without limits |
| OpenRouter `:free` models | $0 | Yes | Not usable with this app as it stands; see below |
| `record` or `live` on Haiku 5.5 | About $0.003 a CV | Yes | Making recordings, final checks |
| Test harness on Haiku 5.5 | About $0.19 a run | Yes | Choosing prompts and models |

You need Java 21 and Node.js 22.13 or later. You don't need Docker, a database or a cloud account. GitHub Actions is free for public repositories.

### Daily set-up

```bash
LIMITS_VISITOR_CVS_PER_DAY=1000 LIMITS_DAILY_CVS=1000 ./mvnw spring-boot:run
cd web && npm install && npm run dev    # in a second terminal
```

The limits are raised because **the limit of 3 CVs a day applies in every mode, including on your laptop**. Without this, the fourth try returns a 429 until you restart the app.

### Spend once, then replay for free

1. In OpenRouter, turn automatic top-up off, and create a dev key with a small limit, such as $2.
2. Run in `record` mode and tailor a few made-up CVs. Two or three are enough to build against.
3. Commit the files in `recordings/`, and work in `replay` mode from then on.

A recording only matches the exact same CV, advert, model and prompt version. Changing the version of a prompt means recording again.

### Local model with Ollama

[Ollama](https://docs.ollama.com/api/openai-compatibility) offers the same kind of API as OpenRouter, so no code change should be needed:

```bash
AI_MODE=live OPENROUTER_API_KEY=local \
OPENROUTER_URL=http://localhost:11434/v1/chat/completions \
AI_MODEL=<model> AI_CHECK_MODEL=<model> AI_TIMEOUT=10m \
./mvnw spring-boot:run
```

- **Tested:** the app accepts these settings and completes a request against a stand-in server.
- **Not tested:** Ollama itself. The app also sends OpenRouter's `provider` field, which Ollama should ignore.
- **Which model:** candidates are Granite 4.2 3B or Qwen3 8B on an 8 GB machine, and gpt-oss-20b on 16 GB. These come from third-party guides.
- **Limits:** use it to check that things work, not to judge quality. Small models may return invalid JSON, and results won't carry over to Haiku. The harness can't use it, because its address is fixed in the code.

### Why OpenRouter's free models don't fit

- The app always asks for providers that keep no data (`zdr`). I couldn't confirm that any free model qualifies, so requests may be refused.
- Accounts that have bought under $10 of credit get [50 free requests a day](https://openrouter.ai/docs/faq). One harness run makes about 155 calls.
- The harness won't start for a model it has no price for.

At $0.19 a run, paying for Haiku is simpler than working around this.

### Eval budget

| Step | Estimated cost |
|---|---|
| Record 3 made-up CVs on Haiku | $0.01 |
| One Haiku harness run | $0.19 |
| 10 more Haiku runs while tuning prompts | $1.90 |
| One Sonnet 5.6 run to compare | $2.04 |
| **Total** | **$4.14** |

Retries could double a run's cost. Card purchases carry a [5.5% fee, $0.80 minimum](https://openrouter.ai/docs/faq), and $5 is reported to be the smallest purchase. These estimates assume token counts that haven't been measured, so check the real cost after the first recording.

## 2. Hosting

### What the app needs

I built the app and measured it in `fake` mode with CPU and memory limits like those of small hosts.

| Measure | Result |
|---|---|
| Memory, idle and after 60 requests | About 145 MB and 155 MB |
| Works with a 256 MB limit | Yes |
| Start-up on 1 CPU | 3.6 s |
| Start-up on 0.5 CPU | 7.6 s |
| Start-up on 0.1 CPU (Render's free size) | 41 to 45 s |
| Same, with class data sharing | 28 to 31 s |
| Built page | 2.7 MB |

- **Memory isn't a problem.** 512 MB is plenty, and 256 MB may do. Live mode will use somewhat more.
- **Slow starts come from the CPU share.** Class data sharing (a cache of loaded Java classes) cuts about a quarter. It needs a small `Dockerfile` change.
- **Requests can be long.** A CV takes two AI calls, and up to four with retries, each allowed 90 seconds. Hosts that cut requests off at 30 or 60 seconds are a poor fit.
- **Limits are held in memory**, so run exactly one copy of the backend.

### Backend options

Cheapest first. All prices exclude AI and the domain.

| Option | Monthly cost | Slow first request? | Code changes | Main catch |
|---|---|---|---|---|
| **Render free** (configured) | $0 | Yes, about a minute after 15 idle minutes | None | Slow wake-up |
| **Fly.io Free plan**, 512 MB | $0 within the $5 allowance | No, if always on | Config only | Card needed; over $5, the whole month is billed |
| **AWS Lambda** | $0 at demo traffic | Some; SnapStart reduces it | Some | Most to learn |
| **Google Cloud Run** | $0 at demo traffic | Yes, a few seconds | Small | Billing account needed; one more cloud |
| Oracle Cloud Always Free VM | $0 | No | Config only | You run the server; idle machines can be reclaimed |
| AWS Lightsail, IPv6 only / IPv4 | $3.50 / $5 | No | Config only | You run the server |
| Hetzner CX23 | About €6 with IPv4 | No | Config only | You run the server; reported stock shortages |
| **Render Starter** | $7 | No | None | Highest price here, least work |

Notes on each:

- **Render:** the [Hobby workspace](https://render.com/pricing) includes 5 GB of bandwidth and 2 custom domains. 750 free hours a month is enough for one service. The page already wakes the backend when it loads, so much of the wait passes while the visitor pastes their CV.
- **Fly.io:** the [Free plan](https://fly.io/pricing/) gives $5 of usage a month once you add a card. It is new, so check the terms. Set `LIMITS_CLIENT_IP_HEADER=Fly-Client-IP`, keep one machine, and repeat the README's visitor limit check.
- **Cloud Run:** [180,000 vCPU-seconds free a month](https://cloud.google.com/run/pricing) covers about 3,000 CVs, if each takes 60 seconds on 1 vCPU. The app would need a safe way to read the visitor's address. Google says its own [custom domain mapping](https://docs.cloud.google.com/run/docs/mapping-custom-domains) isn't production-ready, and [Firebase Hosting](https://firebase.google.com/docs/hosting/cloud-run) stops requests at 60 seconds, so use the default address.
- **AWS App Runner** is [reported closed to new customers](https://en.wikipedia.org/wiki/AWS_App_Runner) since April 2026, so ignore older guides that suggest it.
- **Virtual servers** (Lightsail, Hetzner, Oracle) also need updates, HTTPS and monitoring from you. That is poor value for one small app, unless you will host several.

### Page options

| Option | Monthly cost | Notes |
|---|---|---|
| **GitHub Pages** (configured) | $0 | Custom domain and HTTPS included |
| S3 and CloudFront | $0 on CloudFront's Free plan, plus cents for S3 | Good AWS practice; more to set up |
| Render static site | Expected to be $0 | I couldn't confirm the price |

### Your AWS domain

The domain can stay registered with AWS wherever the app is hosted. Only DNS records change.

| DNS choice | Cost | Notes |
|---|---|---|
| **Keep Route 53** | [$0.50 a month](https://aws.amazon.com/route53/pricing/) | Simplest. AWS creates the zone when you register a domain, so you may already pay this |
| CloudFront Free plan | $0 | [Includes the Route 53 zone](https://docs.aws.amazon.com/AmazonCloudFront/latest/DeveloperGuide/flat-rate-pricing-plan.html), if CloudFront serves your page. Not available to accounts on the AWS Free Tier |
| Another provider's free DNS | $0 | Move the records, then delete the Route 53 zone. Saves $6 a year |

To put the page on `cv.example.com` (replace it with your own name):

1. In GitHub, [verify the domain](https://docs.github.com/en/pages/configuring-a-custom-domain-for-your-github-pages-site/verifying-your-custom-domain-for-github-pages) for your account. This helps stop others claiming it.
2. In the repository's Pages settings, set the custom domain to `cv.example.com`.
3. In Route 53, add a `CNAME` record from `cv.example.com` to `connell-l.github.io`.
4. Change `ALLOWED_ORIGIN` in `render.yaml` to `https://cv.example.com`. Otherwise the browser blocks every request to the backend.
5. Turn on **Enforce HTTPS** when GitHub offers it, which can take up to 24 hours.

The backend can keep its `onrender.com` address, as visitors never see it.

### Expected totals

| Set-up | Hosting | DNS | AI, 50 CVs on Haiku | Total a month |
|---|---|---|---|---|
| **GitHub Pages and Render free** | $0 | $0.50 | $0.15 | **$0.65** |
| GitHub Pages and Fly.io | $0 | $0.50 | $0.15 | $0.65 |
| CloudFront and Lambda | About $0 | $0 | $0.15 | About $0.15 |
| GitHub Pages and Render Starter | $7 | $0.50 | $0.15 | $7.65 |

The domain's yearly renewal is extra. The $5 monthly limit on the OpenRouter key caps the AI cost in every set-up.

### Order to do it in

1. Deploy to Render and GitHub Pages in `fake` mode, and add the domain.
2. Record a few CVs, run the evals and choose a model.
3. Follow [Going live](../README.md#going-live) in the README.
4. Time the wake-up as a visitor would see it. Move to Fly.io only if it is too slow.

## Check before relying on this

Most vendor sites couldn't be opened from the research environment. Figures come from search results, mainly summaries of the vendors' own pages. Only the Google Cloud pricing page was opened directly. Oracle, Hetzner and Ollama model details come from third-party sites.

- **Zero data retention for Haiku 5.5.** I couldn't confirm that it has a qualifying provider. If it doesn't, every live call fails. Check the [list](https://openrouter.ai/api/v1/endpoints/zdr) before buying credit.
- **What `zdr` allows.** [OpenRouter's documentation](https://openrouter.ai/docs/features/provider-routing) says it can still route to "Safety Retention" endpoints unless your account is set to ZDR only. Check this before the page promises that nothing is kept.
- **Fly.io's Free plan**, before adding a card.
- **Your AWS account type.** Accounts on the newer [AWS Free plan](https://aws.amazon.com/free/) close after 6 months or when credits run out. Make sure the one holding your domain is on a paid plan.
