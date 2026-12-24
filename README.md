# Curriculo-AI

Curriculo-AI tailors your CV to a job advert using AI.

## Status

Early development. So far there is a Spring Boot backend with a health check; CV tailoring is not built yet.

## Run it

You need Java 21. No API key is needed.

```bash
./mvnw spring-boot:run
```

Then, in another terminal:

```bash
curl http://localhost:8080/api/health   # {"status":"ok"}
```

## Test it

```bash
./mvnw verify
```

GitHub Actions runs the same command on every pull request.

On Windows, use `mvnw.cmd` in place of `./mvnw`.

## The idea

1. You provide your CV and the job advert you want to apply for.
2. AI compares the two.
3. You get back a version of your CV tailored to that job.

## Plan

See the [architecture and cost plan](docs/architecture.md) for the proposed design, local dev mode, test harness and running costs.

## Licence

Released under the [MIT License](LICENSE).
