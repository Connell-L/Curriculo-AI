# Low-cost database plan

Researched on 24 December 2026. Prices are in US dollars, before tax. Nothing here is built.

## Recommendation

1. **Don't add a database yet.** The first version stores nothing, and the limit on the OpenRouter key already protects your money.
2. **When you need one, use Postgres on Neon's Free plan: $0.** It works with Render, Fly.io and Lambda, doesn't expire, and suits both daily limits and saved CVs.
3. **If the backend moves to Lambda** and you only need the daily limits, use DynamoDB instead. It costs about $0 and is worth learning.

## When a database is worth adding

| Trigger | What it would store | Best choice |
|---|---|---|
| Demo is live on one server | Nothing | None |
| Daily limits must survive restarts | A few counters | Neon |
| Backend runs on Lambda | A few counters | DynamoDB |
| Users want accounts and saved CVs | Users, CVs, adverts, results | Neon |

**Size:** a saved CV, advert and result should take around 50 KB, at a rough guess. 1 GB would then hold about 20,000 of them, so free plans are big enough. What matters is whether a plan expires, pauses or needs maintenance.

## Postgres hosts

| Host | Cost a month | Storage | Main catch |
|---|---|---|---|
| **[Neon Free](https://neon.com/docs/introduction/plans)** | $0 | 1 GB | Sleeps after 5 idle minutes; stops if the monthly compute allowance runs out |
| [Aurora DSQL](https://aws.amazon.com/rds/aurora/dsql/pricing/) (AWS) | $0 in the free allowance | 1 GB | [Differs from standard Postgres](https://aws.amazon.com/blogs/database/dsql-sql-dialect-how-amazon-aurora-dsql-differs-from-single-instance-postgresql/) |
| [Supabase Free](https://supabase.com/pricing) | $0 | 500 MB | Paused after a week without use; next plan is $25 |
| [Fly.io Developer](https://docs.fly.io/postgres/developer-plan) | $4 | 1 to 5 GB | Best only if the backend is on Fly.io |
| [Render Basic](https://render.com/articles/render-vs-replit) | $6 | 1 GB | Paid |
| [Render Free](https://render.com/docs/free) | $0 | 1 GB | **Expires after 30 days**, then is deleted |

**Neon's allowance:** 100 compute hours a month at full size 1 is about 400 hours at the smallest size, 0.25. It bills nothing extra on the Free plan. It stops the database instead, so don't add a check that wakes it every few minutes.

**Fly.io's sums:** a 512 MB backend ($3.69) plus Postgres ($4) is $7.69. That is over the Free plan's $5, so the whole amount is billed.

## Alternatives to Postgres

| Database | Type | Lowest cost | Daily limits | Accounts and CVs | Verdict |
|---|---|---|---|---|---|
| **[DynamoDB](https://aws.amazon.com/dynamodb/pricing/)** | Key-value | About $0 | Very good | Possible, but harder to query | **Best with Lambda** |
| **SQLite on a disk** | SQL, in one file | $0.15 per GB on Fly.io | Good | Good | **Best if one Fly.io server is enough** |
| [Upstash Redis](https://upstash.com/pricing/redis) | Key-value | $0 for 500,000 commands | Very good | Poor | Simplest for limits alone |
| [Turso](https://aibizhub.io/articles/turso-pricing/) | Hosted SQLite | $0 for 5 GB | Good | Good | Check Java support first |
| [TiDB Cloud Starter](https://fastero.com/blog/free-mysql-database) | MySQL-compatible | $0 for 5 GB | Good | Good | The free choice if you prefer MySQL |
| [Firestore](https://firebase.google.com/docs/firestore/quotas) | Documents | $0 for 1 GB | Good | Good | Sensible only on Google Cloud |
| [MongoDB Atlas](https://www.mongodb.com/pricing) | Documents | $0 for 512 MB, then $8 | Fair | Good | Idle free clusters may be switched off |
| [Cloudflare D1](https://developers.cloudflare.com/d1/platform/pricing/) | Hosted SQLite | $0 for 5 GB | Fair | Fair | Built for Cloudflare Workers, not Java |

- **SQL or not?** Users, CVs and results are linked records, which suits SQL. Counters suit key-value stores.
- **SQLite needs a permanent disk and one server.** That rules out Render's free service and Lambda, which don't keep files. On Fly.io, the backend and a 1 GB disk come to about $3.84, inside the $5 allowance. You must arrange backups.
- **Avoid Aiven's free MySQL.** It was [reported closed](https://fastero.com/blog/free-mysql-database) in November 2026, with remaining databases deleted on 21 December.

### Why Neon first

- One database covers both likely needs, so you wouldn't have to migrate from a counter store later.
- It is ordinary Postgres. Moving to another host means a standard export and a new address.
- Postgres and Spring work well together, and the skill is widely used.

The cost is one more company handling your data, and a short delay when the database wakes. I haven't measured that delay.

## The plan

### Stage 0: now, $0

Launch with no database. Keep the counters in memory.

### Stage 1: lasting daily limits, $0

Do this if resets are being abused, or when moving to Lambda.

1. Put `Limits` behind an interface with two versions, `memory` and `postgres`, as `AiClient` does for AI modes. Keep `memory` as the default, so local work still needs no database.
2. Add Spring JDBC, the Postgres driver and Flyway, which applies table changes in order. Avoid JPA for so few queries.
3. Create one table:

   ```sql
   create table daily_count (
     day   date    not null,
     name  text    not null,   -- 'cvs', 'spent_usd' or 'visitor:<hash>'
     total numeric not null,
     primary key (day, name)
   );
   ```

4. Check and add in one statement, so two requests at once can't both take the last place:

   ```sql
   insert into daily_count values (current_date, ?, 1)
   on conflict (day, name) do update set total = daily_count.total + 1
   where daily_count.total < ?
   returning total;     -- no row means the limit is reached
   ```

   Set the database session to UTC, because the app's day is a UTC day. Run the visitor and overall checks in one transaction, so a refused CV isn't counted.
5. Never store a visitor's address. Store a hash made with a secret key, and delete rows after a day or two.
6. If the database can't be reached in `live` mode, refuse the CV. Otherwise an outage switches the limits off.

The SQL is a sketch and hasn't been run.

### Stage 2: accounts and saved CVs, $0 to start

Do this only if people ask for it. It changes the project from storing nothing to holding personal data.

| Table | Holds |
|---|---|
| `app_user` | Email, sign-in ID, date created |
| `cv` | Owner, title, text, date |
| `tailoring` | CV, advert, result as `jsonb`, model, prompt version, cost, date |

Before launch:

- **Sign-in:** use an existing provider, such as Google or GitHub. Don't store passwords.
- **Access:** filter every query by the signed-in user, and test that one user can't open another's CV.
- **Deletion:** offer "delete my account", and remove old CVs automatically, for example after 90 days without use. UK rules set no fixed period, but you must [delete what you no longer need](https://ico.org.uk/for-organisations/uk-gdpr-guidance-and-resources/data-protection-principles/a-guide-to-the-data-protection-principles/storage-limitation/).
- **Privacy notice:** rewrite it, and choose a UK or EU region if available. CVs can reveal health, religion or union membership, which need extra care. Check whether you must pay the ICO's data protection fee.
- **Backups:** export weekly to private, encrypted storage, delete old exports, and practise restoring one. Never keep exports in this public repository.

### Stage 3: outgrowing free

| Sign | Move to | Rough cost |
|---|---|---|
| Over 1 GB, or compute runs out | Neon Launch | $0.106 per compute hour and $0.35 per GB |
| You want a fixed bill | Render Basic or Fly.io Developer | $6 or $4 |
| Everything is on AWS | Compare Aurora DSQL and RDS then | Not priced here |

As an example, 50 compute hours and 2 GB on Neon Launch would be about $6 a month.

## Local development: $0

- **Everyday work:** the `memory` version, with nothing to install.
- **Database work:** Postgres in Docker, for example `docker run --rm -e POSTGRES_PASSWORD=dev -p 5432:5432 postgres:17`.
- **Tests:** Testcontainers starts a real Postgres for each run, and works on GitHub Actions. Avoid testing on H2, which behaves differently.
- **DynamoDB:** AWS offers DynamoDB Local, which also runs in Docker.

## Check before relying on this

- Prices come from search results, mainly summaries of the vendors' own pages. Turso and TiDB figures come from third-party sites.
- Regions, Neon's wake-up time and Turso's Java support weren't checked.
- The privacy points are a starting list, not legal advice. The special category and fee points weren't looked up.
- Advice on Flyway, Testcontainers, H2 and DynamoDB Local is general knowledge.
