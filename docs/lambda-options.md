# Learning AWS Lambda with Curriculo-AI

Researched on 24 December 2026. Prices are in US dollars, before tax.

## In short

- Lambda runs your code only when a request arrives, and charges for the time it runs. At demo traffic, this app should cost $0.
- **Start small:** put `ClaimChecker` on Lambda as a plain Java function. It needs no AI, key or network.
- **Then run the whole app** with Lambda Web Adapter, SnapStart and a function URL. This keeps Spring Boot almost unchanged.
- Keep Render as the live site while you learn.

## How Lambda differs from a normal server

| | Server (Render, Fly.io) | Lambda |
|---|---|---|
| Running | All the time, or until it sleeps | Only during requests |
| Paying | For the machine | For requests, and memory multiplied by time |
| Several requests at once | One copy handles many | One copy handles one; AWS starts more |
| Memory between requests | Kept | May vanish, and isn't shared between copies |
| First request | Slow only after sleep | Slow whenever a new copy starts (a "cold start") |

## Words you will meet

| Word | Meaning |
|---|---|
| Handler | The method Lambda calls for each request |
| Event | The request, passed to the handler as JSON |
| Execution environment | One running copy of your function |
| Function URL | A free HTTPS address for one function |
| SnapStart | Starts new copies from a saved snapshot of your started app |
| SAM | AWS's tool to describe, test and deploy functions from one file |
| IAM role | What the function is allowed to do in AWS |

## Kinds of Lambda

In 2026 AWS split Lambda into several kinds, so newer guides may not match older ones.

- **Event Functions** are the original kind, and **the one to learn**. They support Java.
- **Web Functions** run a normal web server, but [support Node.js only](https://aws.amazon.com/blogs/compute/exploring-aws-lambda-web-functions-for-building-web-applications/) for now.
- **Managed Instances and MicroVMs** are for heavier or special workloads. Skip them.

## Options for running this app

| Option | Change needed | What it teaches | Verdict |
|---|---|---|---|
| **A. Plain Java function** | A small handler class | How Lambda really works | **Start here**, with `ClaimChecker` |
| **B. Lambda Web Adapter** | A start script and settings | Deployment, SnapStart, limits | **Best for the whole app** |
| C. AWS Serverless Java Container | A library and a handler | How web frameworks map to events | Works, but its tests cover Spring Boot 4.0 and this app uses 4.2 |
| D. Spring Cloud Function | Rewrite endpoints as functions | Portable functions | More change than this app needs |
| E. GraalVM native image | A different build | Fast starts without SnapStart | Later; harder to build and debug |
| F. Rewrite in Node.js | Everything | Web Functions | Not worth it; loses the tested Java code |

With B, the [adapter](https://github.com/aws/aws-lambda-web-adapter) starts the app as usual and turns each Lambda event into an ordinary web request.

## Options for the web address

| Option | Longest request | Extra cost | Custom domain | Fit |
|---|---|---|---|---|
| **Function URL** | The function's own timeout (15 minutes or more) | None | No | **Best here** |
| HTTP API (API Gateway) | [30 seconds, fixed](https://docs.aws.amazon.com/apigateway/latest/developerguide/http-api-quotas.html) | Per request | Yes | Too short for two AI calls |
| CloudFront in front of a function URL | [30 seconds by default, up to 120](https://docs.aws.amazon.com/AmazonCloudFront/latest/DeveloperGuide/cloudfront-limits.html) | $0 on its Free plan | Yes | Possible, but retries may be cut off |

The page can use your domain and call the function URL behind the scenes. Visitors won't see the difference.

## What would have to change in Curriculo-AI

1. **Limits.** `Limits.java` counts in memory, but each Lambda copy has its own memory. Either:
   - set reserved concurrency to 1, so there is only one copy. This is simple, but a second visitor at the same moment is refused with a 429, which the page wrongly reports as the 3 CV limit. New AWS accounts may also have too little concurrency to reserve any; or
   - keep the counts in DynamoDB, a database with a free allowance. This is better, and a good later lesson.
2. **Visitor's address.** The app reads one plain header. The adapter passes the address inside a JSON header, `x-amzn-request-context`, so this needs a few lines of code.
3. **Timeout.** Lambda's default is a few seconds. A CV can take up to 6 minutes with every retry, so set 400 seconds.
4. **Cross-origin settings.** Set these in Spring or on the function URL, not both. Duplicate headers make browsers reject the reply.
5. **The API key.** Never put it in the template or the repository. Use a Parameter Store secure string.

The OpenRouter key's own limit stays the real safety net for AI spending.

## Cost

The [monthly free allowance](https://aws.amazon.com/lambda/pricing/) is 1 million requests and 400,000 GB-seconds, and doesn't expire.

| Example | Use | Cost |
|---|---|---|
| One CV: 1 GB of memory for 60 seconds | 60 GB-seconds | $0.001 without the free allowance |
| 50 CVs a month | 3,000 GB-seconds | $0 |
| The app's cap of 80 CVs a day | 144,000 GB-seconds | $0 |

- The 60 seconds is a guess until live runs are timed.
- You pay while the function waits for the AI. That is why Lambda gets poor value for slow AI calls at high traffic, though not at this scale.
- [SnapStart has no extra charge](https://aws.amazon.com/lambda/pricing/) for Java's managed runtimes.
- Logs and stored files are billed separately, usually at cents. Keep logs for 7 days, not forever.

**Protect yourself first:** create an AWS Budget with an email alert at $1. It warns you, but doesn't stop spending. Use a separate IAM user or role with multi-factor sign-in, never the root account.

## Learning path

Each step works by itself, so you can stop at any point.

### 1. Write a function and test it locally

No AWS account is needed. Wrap the existing checker, in the same package because the class isn't public:

```java
package dev.connell.curriculo;

import com.amazonaws.services.lambda.runtime.Context;
import com.amazonaws.services.lambda.runtime.RequestHandler;

public class CheckHandler implements RequestHandler<CheckHandler.Input, TailorResponse> {

    public record Input(String cv, TailorResponse response) {}

    @Override
    public TailorResponse handleRequest(Input input, Context context) {
        return ClaimChecker.check(input.cv(), input.response());
    }
}
```

This is a sketch and hasn't been run. It needs the `aws-lambda-java-core` library. Lambda's built-in JSON conversion may not handle records. If so, use `RequestStreamHandler` and convert with Jackson.

**You'll learn:** handlers, events, and keeping logic apart from AWS code.

### 2. Run it as Lambda would

Install Docker and the AWS SAM command line tool, both free for personal use. Then:

```bash
sam build
sam local invoke CheckFunction -e events/check.json
```

**You'll learn:** templates and test events. SAM is enough here. LocalStack, which older guides suggest, [now needs an account](https://dev.to/peytongreen_dev/localstack-killed-its-free-tier-heres-how-to-test-aws-in-python-for-free-in-2026-12me).

### 3. Deploy it, call it and delete it

```bash
sam deploy --guided
sam logs --stack-name <name> --tail
sam delete
```

Call it with `sam remote invoke` first. A public address isn't needed yet.

**You'll learn:** IAM roles, logs, and removing everything cleanly.

### 4. Run the whole app in `fake` mode

Package the app as a zip with a `run.sh` that starts it. The main settings are:

```yaml
CurriculoFunction:
  Type: AWS::Serverless::Function
  Properties:
    Runtime: java21
    Handler: run.sh
    CodeUri: build/lambda/
    MemorySize: 1024
    Timeout: 400
    AutoPublishAlias: live
    SnapStart:
      ApplyOn: PublishedVersions
    Layers:
      - !Sub arn:aws:lambda:${AWS::Region}:753240598075:layer:LambdaAdapterLayerX86:30
    Environment:
      Variables:
        AWS_LAMBDA_EXEC_WRAPPER: /opt/bootstrap
        AWS_LWA_READINESS_CHECK_PATH: /api/health
        AI_MODE: fake
    FunctionUrlConfig:
      AuthType: NONE
```

This is an outline and hasn't been deployed. Check the current layer version in the [adapter's README](https://github.com/aws/aws-lambda-web-adapter). `AuthType: NONE` makes the address public, so stay in `fake` mode.

**Experiment:** time the first request with and without SnapStart, and with 512 MB, 1 GB and 2 GB of memory. More memory also means more CPU. On a 1 CPU machine here, the app started in 3.6 seconds.

**You'll learn:** cold starts, versions, aliases and tuning.

### 5. Make it ready for real use

1. Move the daily limits to DynamoDB, and read the visitor's address safely.
2. Deploy from GitHub Actions using short-lived credentials (OIDC), not stored AWS keys.
3. Repeat the README's visitor limit check against the function URL.
4. Point the page at the new address, then switch to `live`.

**You'll learn:** state, least-privilege permissions and automated deployment. This also gives you a real before-and-after comparison to discuss in interviews.

## Learning resources

- [Java on AWS Lambda workshop](https://catalog.workshops.aws/java-on-aws-lambda/en-US): AWS's own, and the best match. It moves a Spring app to Lambda and covers SnapStart and GraalVM. The [code is on GitHub](https://github.com/aws-samples/aws-lambda-java-workshop).
- [SAM Hello World tutorial](https://docs.aws.amazon.com/serverless-application-model/latest/developerguide/serverless-getting-started-hello-world.html): your first deployment, step by step.
- [Building Lambda functions with Java](https://docs.aws.amazon.com/lambda/latest/dg/lambda-java.html): the reference for handlers and packaging.
- [SnapStart guide](https://docs.aws.amazon.com/lambda/latest/dg/snapstart.html): read before step 4.
- [Baeldung's Java and Lambda introduction](https://www.baeldung.com/java-aws-lambda): a shorter, unofficial start.

## Is Lambda right for this app?

| Goal | Best choice |
|---|---|
| Get the demo live soonest | Render free |
| Avoid slow first requests with least work | Fly.io, or Render Starter |
| Learn AWS and have something to show for it | **Lambda** |

Do both: go live on Render, then build the Lambda version beside it. See [hosting options](hosting-options.md) for the full comparison.

## Check before relying on this

AWS's sites couldn't be opened from the research environment, so these facts come from search results, mainly summaries of AWS's own pages. Advice on default timeouts, duplicate headers, IAM and Parameter Store is general knowledge that wasn't looked up. No code here has been run on AWS.
