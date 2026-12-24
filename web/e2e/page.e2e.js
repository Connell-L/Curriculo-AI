import { execFile } from 'node:child_process'
import { fileURLToPath } from 'node:url'
import { promisify } from 'node:util'
import { getDocument } from 'pdfjs-dist/legacy/build/pdf.mjs'
import { button, cvPreview, expect, NAME, policyViolations, resultHeading, runRows, submit, test } from './app.js'

const HTML = '<img src="x" onerror="window.attacked = true"><script>window.attacked = true</script><b>bold</b>'

async function expectNoHtml(page) {
  // An image's error handler would run a moment after the image is added.
  await page.waitForLoadState('networkidle')
  expect(await page.evaluate(() => window.attacked)).toBeUndefined()
  await expect(page.locator('main :is(img, script, b), .printed :is(img, script, b)')).toHaveCount(0)
}

test('shows HTML in a CV as text', async ({ page, open }) => {
  await open({ AI_FAKE_SCENARIO: 'false-claim' })

  // The first line is flagged and the second isn't, so they are shown in different ways.
  await submit(page, `${NAME} ${HTML}\n${HTML}`, HTML)

  await expect(cvPreview(page).getByText(`${NAME} ${HTML}`, { exact: true })).toBeVisible()
  await expect(cvPreview(page).getByText(HTML, { exact: true })).toBeVisible()
  await button(page, 'Save as PDF').click()
  await expect(page.locator('.printed li').last()).toHaveText(HTML)
  await expectNoHtml(page)
})

test("shows HTML in the AI's reply as text", async ({ page, open, servers }) => {
  // A heading must be a short line of the CV, or it is replaced.
  const heading = '<img src="x" onerror="alert(1)">'
  const part = { id: 'p1', original: NAME, tailored: `${NAME} ${HTML}` }
  // A match needs a part that isn't flagged.
  const unflagged = { id: 'p2', original: heading, tailored: heading }
  const bullets = [part, unflagged]
  const reply = {
    sections: [{ heading, entries: [{ employer: null, dates: null, qualification: null, bullets }] }],
    matched: [{ requirement: `Met: ${HTML}`, partId: 'p2' }],
    gaps: [HTML],
    flags: [],
    aiCheckCompleted: false,
  }
  const flags = [{ partId: 'p1', claim: HTML, reason: HTML }]
  const openRouter = await servers.openRouter(({ input }) => (input.parts ? { flags } : reply))
  await open({ AI_MODE: 'live', OPENROUTER_URL: openRouter.url, OPENROUTER_API_KEY: 'dummy-key' })

  await submit(page, `${NAME}\n${heading}`)

  await expect(cvPreview(page).getByRole('heading')).toHaveText(heading)
  await expect(cvPreview(page).locator('mark')).toHaveText(HTML)
  await expect(page.getByText(`“${HTML}”: ${HTML}`)).toBeVisible()
  // The matched requirement and the gap.
  await expect(page.locator('.fit li')).toHaveText([`Met: ${HTML}`, HTML])
  await expectNoHtml(page)
})

test('a build for another origin works from the allowed address only, and never shows run details', async ({
  page,
  servers,
}, testInfo) => {
  // Fixed, as the backend has to be told the page's address before the page is built with the backend's.
  const port = 4517
  const backend = await servers.backend({ ALLOWED_ORIGIN: `http://localhost:${port}`, AI_RUN_DETAILS: 'true' })
  const outDir = testInfo.outputPath('dist')
  await promisify(execFile)('npm', ['run', 'build', '--', '--outDir', outDir], {
    cwd: fileURLToPath(new URL('..', import.meta.url)),
    env: { ...process.env, VITE_API_URL: `${backend.url}/` },
  })
  const allowed = await servers.page({ outDir, port })
  const other = await servers.page({ outDir })
  const violations = policyViolations(page)

  await page.goto(allowed.url)
  // The backend's address is in the policy, without the path or the slash it was given with.
  expect(await policy(page)).toContain(`; connect-src 'self' ${backend.url};`)
  await expect(page.getByText('no AI is connected')).toBeVisible()
  const response = page.waitForResponse('**/api/tailor')
  await submit(page, NAME)
  await expect(resultHeading(page)).toBeVisible()
  expect((await response).url()).toBe(`${backend.url}/api/tailor`)
  // The backend sent them, but the browser doesn't let a page on another origin read them.
  expect(await (await response).headerValue('X-Run-Details')).toContain('"mode":"fake"')
  await expect(runRows(page)).toHaveCount(0)

  // The page can't send this much itself, so the request is padded on its way out.
  await page.route('**/api/tailor', (route) =>
    route.continue({ postData: route.request().postData() + ' '.repeat(200_000) }),
  )
  await page.goto(allowed.url)
  await submit(page, NAME)
  await expect(page.getByRole('alert')).toContainText('too large to send')
  await page.unroute('**/api/tailor')

  await page.goto(other.url)
  await submit(page, NAME)
  await expect(page.getByRole('alert')).toContainText("Couldn't reach the server")
  // The refusal is the backend's: the policy allows both pages to ask.
  expect(violations).toEqual([])
})

const policy = (page) => page.locator('meta[http-equiv="Content-Security-Policy"]').getAttribute('content')

test('lists what was left out, only on the page', async ({ page, open, servers }) => {
  const part = { id: 'p1', original: NAME, tailored: NAME }
  const reply = {
    sections: [{ heading: 'CV', entries: [{ employer: null, dates: null, qualification: null, bullets: [part] }] }],
    matched: [],
    gaps: [],
    flags: [],
    aiCheckCompleted: false,
  }
  const openRouter = await servers.openRouter(({ input }) => (input.parts ? { flags: [] } : reply))
  await open({ AI_MODE: 'live', OPENROUTER_URL: openRouter.url, OPENROUTER_API_KEY: 'dummy-key' })
  await page.setViewportSize({ width: 360, height: 640 })
  // A long web address has nowhere to wrap.
  const address = `https://example.com/${'long'.repeat(40)}`

  await submit(page, `${NAME}\n• BSc Computer Science\n<b>${address}</b>`)

  const panel = page.getByRole('region', { name: 'Left out of this version' })
  await expect(panel.getByRole('listitem')).toHaveText(['BSc Computer Science', `<b>${address}</b>`])
  await expect(panel.locator('b')).toHaveCount(0)
  expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(360)
  await button(page, 'Save as PDF').click()
  expect((await pdfText(page)).text).toBe(`CV ${NAME}`)
})

test.describe('on a phone', () => {
  test.use({ viewport: { width: 360, height: 640 }, isMobile: true, hasTouch: true })

  test('fits the screen without sideways scrolling, with buttons big enough to tap', async ({ page, open }) => {
    await open({ AI_FAKE_SCENARIO: 'false-claim', AI_RUN_DETAILS: 'true' })
    const expectToFit = async () => {
      expect(await page.evaluate(() => document.documentElement.scrollWidth)).toBeLessThanOrEqual(360)
      for (const item of await page.locator('button:visible').all()) {
        const box = await item.boundingBox()
        expect(box.x).toBeGreaterThanOrEqual(0)
        expect(box.x + box.width).toBeLessThanOrEqual(360)
        expect(box.height).toBeGreaterThanOrEqual(44)
      }
    }
    const cv = await page.getByLabel('Your CV').boundingBox()
    const advert = await page.getByLabel('Job advert').boundingBox()
    expect(advert.y).toBeGreaterThan(cv.y + cv.height)
    await expectToFit()

    // A long web address has nowhere to wrap.
    await submit(page, `${NAME} https://example.com/${'long'.repeat(40)}\nHelped maintain Java services`)

    await expect(resultHeading(page)).toBeVisible()
    await expectToFit()
    await button(page, 'Keep mine').tap()
    await expect(button(page, 'Change')).toBeVisible()
    await expectToFit()
  })
})

test('saves a PDF with only the final CV, as text', async ({ page, open }) => {
  await open({ AI_FAKE_SCENARIO: 'false-claim' })
  const lines = Array.from({ length: 80 }, (_, i) => `Point ${i + 1}: improved the café’s Łódź ordering service`)
  await submit(page, [NAME, ...lines].join('\n'))
  await expect(resultHeading(page)).toBeVisible()

  await button(page, 'Save as PDF').click()
  const undecided = await pdfText(page)
  expect(undecided.pages).toBeGreaterThan(1)
  expect(undecided.text).toBe(['CV', NAME, ...lines].join(' '))

  await button(page, "Use AI's version").click()
  const accepted = await pdfText(page)
  expect(accepted.text).toBe(['CV', `${NAME}, leading a team of 5`, ...lines].join(' '))
})

/** What the browser's print window would save. Headless Chromium has no print window to click in. */
async function pdfText(page) {
  const data = new Uint8Array(await page.pdf({ preferCSSPageSize: true }))
  const pdf = await getDocument({ data, verbosity: 0 }).promise
  const texts = []
  for (let number = 1; number <= pdf.numPages; number++) {
    const { items } = await (await pdf.getPage(number)).getTextContent()
    texts.push(...items.map((item) => item.str + (item.hasEOL ? ' ' : '')), ' ')
  }
  return { pages: pdf.numPages, text: texts.join('').replace(/\s+/g, ' ').trim() }
}
