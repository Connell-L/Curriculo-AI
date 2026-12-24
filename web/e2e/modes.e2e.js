import { button, cvPreview, expect, NAME, REPLAY, resultHeading, runRows, submit, test } from './app.js'

const CV = `${NAME}\nHelped maintain Java services`

test('fake mode returns the CV unchanged, and says no AI is used', async ({ page, open }) => {
  await open()
  await expect(page.getByText('no AI is connected')).toBeVisible()
  await expect(page.getByRole('heading', { name: 'Sample result' })).toBeVisible()

  await submit(page, CV)

  await expect(resultHeading(page)).toBeFocused()
  await expect(cvPreview(page).getByRole('listitem')).toHaveText([NAME, 'Helped maintain Java services'])
  await expect(page.getByText('No claims were flagged')).toBeVisible()
  await expect(page.getByText('Run details')).toHaveCount(0)
})

test('slow: shows progress until the reply comes', async ({ page, open }) => {
  await open({ AI_FAKE_SCENARIO: 'slow', AI_FAKE_DELAY: '7s' })

  await submit(page, CV)

  await expect(page.getByRole('heading', { name: 'Tailoring your CV' })).toBeFocused()
  await expect(page.getByText('taking longer than usual')).toBeVisible()
  await expect(resultHeading(page)).toBeVisible()
})

test('false-claim: keeps the original wording until the claim is accepted', async ({ page, context, open }) => {
  await context.grantPermissions(['clipboard-read', 'clipboard-write'])
  await open({ AI_FAKE_SCENARIO: 'false-claim' })
  const copied = async () => {
    await button(page, 'Copy as plain text').click()
    await expect(page.getByText('Copied')).toBeVisible()
    return page.evaluate(() => navigator.clipboard.readText())
  }

  await submit(page, CV)

  await expect(page.getByText('1 flagged change left to check')).toBeVisible()
  await expect(cvPreview(page).locator('mark')).toHaveText('leading a team of 5')
  expect(await copied()).toBe(`CV\n\n${CV}`)

  await button(page, "Use AI's version").click()
  await expect(page.getByText("You've checked every flagged change")).toBeVisible()
  expect(await copied()).toBe(`CV\n\n${NAME}, leading a team of 5\nHelped maintain Java services`)
})

for (const [scenario, message, calls] of [
  ['invalid-json', 'Tailoring failed. Please try again.', ['tailor', 'tailor (retry)']],
  ['provider-error', 'Tailoring failed. Please try again.', ['tailor', 'tailor (retry)']],
  // A spent budget isn't retried.
  ['budget-spent', 'The saved sample below shows what a result looks like.', ['tailor']],
]) {
  test(`${scenario}: explains the failure and keeps the input`, async ({ page, open }) => {
    await open({ AI_FAKE_SCENARIO: scenario, AI_RUN_DETAILS: 'true' })

    await submit(page, CV)

    await expect(page.getByRole('alert')).toContainText(message)
    await expect(page.getByLabel('Your CV')).toHaveValue(CV)
    await expect(button(page, 'Tailor my CV')).toBeEnabled()
    await expect(page.getByRole('heading', { name: 'Sample result' })).toBeVisible()
    await expect(runRows(page).getByRole('rowheader')).toHaveText(calls)
  })
}

test('check-failed: returns the CV with a warning', async ({ page, open }) => {
  await open({ AI_FAKE_SCENARIO: 'check-failed' })

  await submit(page, CV)

  await expect(resultHeading(page)).toBeVisible()
  await expect(page.getByRole('alert')).toContainText('only partly checked')
})

test('replay mode shows the saved reply, and fails if there is none', async ({ page, open }) => {
  await open({ ...REPLAY, AI_RUN_DETAILS: 'true' })
  await expect(page.getByText('no AI is connected')).toBeVisible()

  await submit(page, CV, 'Java developer with Kubernetes')

  await expect(resultHeading(page)).toBeVisible()
  await expect(cvPreview(page).locator('mark')).toHaveText('Helped to maintain')
  await expect(page.getByRole('listitem').filter({ hasText: /^Kubernetes$/ })).toBeVisible()
  // The saved reply matches Java to the flagged line, so it isn't shown as matched.
  await expect(page.locator('.fit li')).toHaveText(['Kubernetes', 'Java'])
  await expect(page.getByRole('heading', { name: 'Gaps or not confirmed' })).toBeVisible()
  await expect(page.locator('.fit')).toContainText('Your CV may still show some of these.')
  await expect(runRows(page)).toContainText(['tailor-v2example/model', 'check-v2example/check-model'])

  await button(page, 'Tailor another CV').click()
  await submit(page, CV, 'Go developer')
  await expect(page.getByRole('alert')).toContainText('Something went wrong')
})

test('live mode calls OpenRouter, retries a bad reply once and shows what it used', async ({ page, open, servers }) => {
  const openRouter = await servers.openRouter(({ input }, number) => {
    if (input.parts) {
      return { flags: [{ partId: 'p2', claim: 'Ran', reason: "The original says 'helped maintain'" }] }
    }
    return number === 1 ? 'Sorry, I can only answer in prose.' : tailored('Ran Java services')
  })
  await open({ ...live(openRouter), AI_RUN_DETAILS: 'true' })
  await expect(page.getByText('sent to OpenRouter and an AI provider')).toBeVisible()

  await submit(page, CV)

  await expect(resultHeading(page)).toBeVisible()
  await expect(cvPreview(page).locator('mark')).toHaveText('Ran')
  await expect(runRows(page).getByRole('rowheader')).toHaveText(['tailor-v2', 'tailor-v2 (retry)', 'check-v2'])
  await expect(page.locator('.run-details')).toContainText('Mode: live')
  await expect(page.locator('.run-details tfoot')).toHaveText(/^Total9,0003,000[\d.]+s\$0\.0024$/)

  expect(openRouter.requests.map(({ key }) => key)).toEqual(Array(3).fill('Bearer dummy-key'))
  expect(openRouter.requests[1].input).toEqual({ cv: CV, advert: 'Java developer' })
  for (const { body } of openRouter.requests) {
    expect(body.provider).toEqual({ data_collection: 'deny', zdr: true })
  }
})

test('live mode stops once the daily budget is spent', async ({ page, open, servers }) => {
  const openRouter = await servers.openRouter(({ input }) => (input.parts ? { flags: [] } : tailored('Ran Java services')))
  await open({ ...live(openRouter), LIMITS_DAILY_USD: '0.001' })

  await submit(page, CV)
  await expect(resultHeading(page)).toBeVisible()
  await button(page, 'Tailor another CV').click()
  await submit(page, CV)

  await expect(page.getByRole('alert')).toContainText('AI budget or daily limit')
  expect(openRouter.requests).toHaveLength(2)
})

test('allows each visitor 3 CVs a day', async ({ page, open }) => {
  await open()
  await expect(page.getByText('You can send up to 3 CVs a day')).toBeVisible()
  for (let cv = 1; cv <= 3; cv++) {
    await submit(page, CV)
    await expect(resultHeading(page)).toBeVisible()
    await button(page, 'Tailor another CV').click()
  }

  await submit(page, CV)

  await expect(page.getByRole('alert')).toContainText("You've reached today's limit of 3 CVs.")
})

test("states and applies the backend's daily limit", async ({ page, open }) => {
  await open({ LIMITS_VISITOR_CVS_PER_DAY: '1' })
  await expect(page.getByText('You can send up to 1 CV a day')).toBeVisible()
  await submit(page, CV)
  await expect(resultHeading(page)).toBeVisible()
  await button(page, 'Tailor another CV').click()

  await submit(page, CV)

  await expect(page.getByRole('alert')).toContainText("You've reached today's limit of 1 CV.")
})

function live(openRouter) {
  return { AI_MODE: 'live', OPENROUTER_URL: openRouter.url, OPENROUTER_API_KEY: 'dummy-key' }
}

function tailored(line) {
  const parts = [
    { id: 'p1', original: NAME, tailored: NAME },
    { id: 'p2', original: 'Helped maintain Java services', tailored: line },
  ]
  return {
    sections: [{ heading: 'CV', entries: [{ employer: null, dates: null, qualification: null, bullets: parts }] }],
    matched: [{ requirement: 'Java', partId: 'p2' }],
    gaps: [],
    flags: [],
    aiCheckCompleted: false,
  }
}
