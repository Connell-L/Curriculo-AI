# Privacy requirements and options

Researched on 24 December 2026. This assumes you run the site from the UK. It is a planning guide, not legal advice. Nothing here is built.

## Recommendation

1. **Keep storing nothing.** It removes most of the work below.
2. **Before switching to `live`,** do five things: set OpenRouter to "ZDR only", host the backend in Frankfurt, publish a privacy notice, ask for clear agreement, and check the data protection fee.
3. **Send less.** Remove contact details in the browser before the CV leaves it. The AI doesn't need them.
4. **Treat accounts and saved CVs as a separate project,** with the extra steps in stage 3.

Expected cost: $0 for the technical work, plus [£52 a year](https://ico.org.uk/for-organisations/data-protection-fee/faqs-data-protection-fee-payment-and-online-registration/) if you must pay the fee (£5 less by direct debit).

## Fix this first

In `live` mode the page says the demo "only asks for providers that don't train on your text or keep it". That isn't quite true with OpenRouter's defaults. On ordinary accounts, `zdr: true` [can still use "Safety Retention" endpoints](https://openrouter.ai/docs/guides/privacy/provider-logging), which may keep prompts and replies to prevent abuse.

- **Set it right:** choose **ZDR only** in OpenRouter's privacy settings. Then check that Haiku 5.5 still works, as fewer providers will qualify.
- **Word it right:** OpenRouter also checks all requests for child abuse material and may keep flagged content. Avoid saying that nothing is ever kept.

## What happens to people's data today

| Data | Where it goes | Kept? |
|---|---|---|
| Word or PDF file | Stays in the browser | No |
| CV and advert text | Backend, then OpenRouter and an AI provider in `live` mode | Not by the app |
| Visitor's address | Backend memory, for daily limits | Until the day's counts are cleared or the app restarts |
| Tokens, cost and time of AI calls | Backend logs | Yes, with no CV text or address |
| Technical logs | GitHub Pages, Render and its proxy | Set by them |

The app uses no cookies, browser storage, analytics or outside fonts, so it needs no cookie banner. Keep it that way.

**CVs are more sensitive than they look.** They hold names, addresses and work history. They can also reveal health, religion, ethnicity or union membership, which UK law calls [special category data](https://ico.org.uk/for-organisations/uk-gdpr-guidance-and-resources/lawful-basis/a-guide-to-lawful-basis/special-category-data/). Some also name referees, who haven't agreed to anything.

## What the rules ask for

| Requirement | What it means here | When |
|---|---|---|
| [Privacy notice](https://ico.org.uk/for-organisations/advice-for-small-organisations/privacy-notices-and-cookies/how-to-write-a-privacy-notice-and-what-goes-in-it/) | Say who you are, what you do with data, who receives it, how long it is kept, and people's rights | Before launch |
| Lawful basis | Choose and record a reason you may use the data | Before launch |
| Special category condition | A second reason for sensitive details, most likely [explicit consent](https://ico.org.uk/for-organisations/uk-gdpr-guidance-and-resources/lawful-basis/special-category-data/what-are-the-conditions-for-processing/) | Before `live` |
| Contracts with suppliers | Accept data processing agreements with Render, OpenRouter and any database host | Before `live` |
| [Transfers abroad](https://ico.org.uk/for-organisations/uk-gdpr-guidance-and-resources/international-transfers/a-brief-guide-to-international-transfers/) | Have a valid safeguard for data sent to the US | Before `live` |
| [Impact assessment (DPIA)](https://ico.org.uk/for-organisations/uk-gdpr-guidance-and-resources/accountability-and-governance/data-protection-impact-assessments-dpias/when-do-we-need-to-do-a-dpia/) | A short risk assessment. AI and sensitive data together point to doing one | Before `live` |
| [Complaints route](https://ico.org.uk/about-the-ico/what-we-do/legislation-we-cover/data-use-and-access-act-2025/the-data-use-and-access-act-2025-what-does-it-mean-for-organisations/) | A clear way to complain, and a reply within 30 days. Required since 19 June 2026 | Before launch |
| [Data protection fee](https://ico.org.uk/for-organisations/data-protection-fee/) | Take the ICO's self-assessment. A public site is unlikely to count as purely personal use | Before launch |
| [Breach reporting](https://ico.org.uk/for-organisations/report-a-breach/personal-data-breach/personal-data-breaches-a-guide/) | Tell the ICO within 72 hours if a breach is likely to put people at risk | Always |
| [Children's code](https://ico.org.uk/for-organisations/uk-gdpr-guidance-and-resources/childrens-information/childrens-code-guidance-and-resources/introduction-to-the-childrens-code/) | Applies if under-18s are likely to use the site. School leavers write CVs, so record what you decide and why | Before `live` |

If you offer the site to people in the EU, similar EU rules may also apply.

## Implementation options

### 1. Sending less personal data

| Option | Effort | Protection | Verdict |
|---|---|---|---|
| A. Ask people to remove contact and sensitive details | Very low | Depends on the visitor | Do now |
| **B. Swap contact details for placeholders in the browser** | Medium | Good for emails, phone numbers, links and postcodes | **Recommended before `live`** |
| C. Detect names and sensitive details automatically | High | Better, but never complete | Not worth it yet |

With B, the page changes `sam@example.com` to `[email]` before sending, then restores it in the result. It must run in the browser, and needs tests that placeholders survive the AI and the claim checks. Tell visitors that names may still be sent.

### 2. Getting agreement

| Option | Verdict |
|---|---|
| A. A notice above the button (today) | Enough for `fake` mode |
| **B. An unticked box, needed only in `live` mode** | **Recommended** |
| C. A separate consent page | More than this needs |

Suggested wording for B:

> My CV may include sensitive details, such as my health, religion or union membership. I agree to it being sent to OpenRouter and an AI provider to tailor my CV.

Let people who disagree remove those details and still use the site. The box isn't stored, so note in your records that the page won't submit without it.

### 3. Where data is processed

| Part | Option | Notes |
|---|---|---|
| Backend | **Render, Frankfurt** | [Region options](https://render.com/docs/regions). Add `region: frankfurt` to `render.yaml` **before the first deploy**, as moving later means making a new service |
| AI | OpenRouter with ZDR only | May be processed in the US. [Routing within the EU](https://openrouter.ai/business/eu) needs a business plan |
| AI, stricter | Call a provider directly | One fewer company sees the data, but you lose easy model comparison |
| Database, if added | **Neon, London** | [Region options](https://neon.com/docs/introduction/regions). It can't be changed later |

**US transfers:** Render says it is certified under the [Data Privacy Framework, including the UK extension](https://render.com/changelog/render-achieves-certification-under-the-eu-us-data-privacy-framework). OpenRouter's [agreement](https://openrouter.ai/assets/data-processing-agreement.pdf) uses the EU's standard clauses. I couldn't confirm that it covers UK transfers or pay-as-you-go accounts, so **read it or ask OpenRouter before going live**.

### 4. Lawful basis

| Use | Suggested basis |
|---|---|
| Tailoring a CV someone submits | Legitimate interests: they asked for it and expect it |
| Sensitive details in it | Explicit consent, in addition |
| Daily limits and logs | Legitimate interests: preventing abuse |
| Accounts and saved CVs | Contract: providing the service they signed up for |

Write one paragraph on each to record your reasoning. This is the part most worth checking with someone qualified.

### 5. Sign-in, if you add accounts

| Option | Cost | Who else sees users' data | Verdict |
|---|---|---|---|
| **Spring Security with Google or GitHub sign-in** | $0 | Only the sign-in company | **Recommended** |
| Clerk | Free to about [50,000 users](https://aibizhub.io/articles/clerk-vs-auth0-vs-supabase-auth-pricing-2026/) | Clerk | Quicker to build |
| Your own passwords | $0 | Nobody | Avoid: most risk |

Put the page and backend on the same domain first, such as `cv.example.com` and `api.example.com`. Browsers often block sign-in cookies between unrelated addresses.

## Plan by stage

### Stage 0: `fake` demo

- [ ] Add a privacy page, linked from the footer, with a contact address
- [ ] Take the ICO fee self-assessment
- [ ] Set the Render region to Frankfurt before deploying
- [ ] Ask visitors to use made-up CVs

CVs still reach your server in this mode, so the notice is needed even with no AI.

### Stage 1: before `live`

- [ ] Choose ZDR only in OpenRouter, and keep prompt logging off
- [ ] Check that the chosen model works with that setting
- [ ] Correct the notice on the page
- [ ] Accept and save the agreements with Render and OpenRouter
- [ ] Confirm the safeguard for US transfers
- [ ] Add the agreement box
- [ ] Swap contact details for placeholders
- [ ] Write the DPIA, lawful basis notes and children's code decision: two or three pages in total, kept private
- [ ] Add a test that no CV text reaches the logs, including on errors

### Stage 2: if daily limits move to a database

- [ ] Store a keyed hash of the address, never the address. It still counts as personal data
- [ ] Delete counts within two days
- [ ] Add the database host to the notice

### Stage 3: accounts and saved CVs

- [ ] Update the DPIA **before** building
- [ ] Make saving a choice for each CV, off by default
- [ ] Test that one user can't open another's data
- [ ] Add "download my data" and "delete my account"
- [ ] Delete CVs after 90 days without use, and warn people first
- [ ] Make sure deleted data also leaves backups within a stated time
- [ ] Turn on multi-factor sign-in for every service you manage
- [ ] Write a one-page breach plan: who to tell, how to shut access, and the 72-hour limit

## Draft privacy notice for `live` mode

Fill in the brackets, and check every statement is true before publishing.

> **Who runs this:** [your name], [contact email].
>
> **What we use:** the CV and job advert you submit, to produce a tailored CV. We also use your internet address, to limit how often the demo is used.
>
> **Why we may use it:** you asked us to tailor your CV, and we need to prevent abuse. If your CV has sensitive details, we rely on your consent.
>
> **Who receives it:** Render, which hosts our server, and OpenRouter, which passes your text to an AI provider. GitHub hosts this page. Some of them are in the US. We rely on [safeguard] to protect your data there.
>
> **How long it is kept:** we don't save your CV, advert or result. Your internet address is held in memory until the server restarts, or is next used after midnight UTC. We use only AI providers that say they don't keep your text or train on it. OpenRouter may keep content that its child safety checks flag.
>
> **Your rights:** you can ask to see, correct or delete your data, or object to its use. As we don't save CVs, we usually have nothing to look up.
>
> **Complaints:** email [contact email]. We'll reply within 30 days. You can also complain to the ICO at ico.org.uk.
>
> **AI can be wrong:** check the result before you use it. No decisions are made about you.

## Check before relying on this

- The ICO's and suppliers' sites couldn't be opened directly. These points come from search summaries of their pages.
- **Not confirmed:** OpenRouter's UK transfer safeguard, whether its agreement covers pay-as-you-go accounts, how long Render keeps logs, and whether you are exempt from the fee.
- The suggested lawful bases, the EU point and the cookie behaviour are general knowledge.
