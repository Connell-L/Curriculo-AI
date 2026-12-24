import { createServer } from 'node:http'
import { fileURLToPath } from 'node:url'
import { expect, NAME, policyViolations, test } from './app.js'

// Made up, and saved by LibreOffice.
const PDF = fileURLToPath(new URL('files/sam-example.pdf', import.meta.url))

/** Another website, which would accept anything sent to it. */
async function startElsewhere() {
  const requests = []
  const server = createServer((request, response) => {
    requests.push(request.url)
    response.writeHead(200, { 'Access-Control-Allow-Origin': '*' }).end()
  })
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve))
  return {
    requests,
    url: `http://127.0.0.1:${server.address().port}/`,
    stop: () => new Promise((resolve) => server.close(resolve).closeAllConnections()),
  }
}

const connect = (url) =>
  fetch(url, { method: 'POST', body: 'a CV' }).then(
    () => 'connected',
    () => 'blocked',
  )

test('has a content security policy before any script, and a favicon it allows', async ({ page, open }) => {
  await open()

  const first = await page.evaluate(() => {
    const policy = document.querySelector('meta[http-equiv="Content-Security-Policy"]')
    return [...document.querySelectorAll('script')].every(
      (script) => policy.compareDocumentPosition(script) & Node.DOCUMENT_POSITION_FOLLOWING,
    )
  })
  expect(first).toBe(true)
  const content = await page.locator('meta[http-equiv="Content-Security-Policy"]').getAttribute('content')
  // With no VITE_API_URL, only the page's own address.
  expect(content).toContain("; connect-src 'self';")
  expect(content).not.toContain('unsafe')
  // Headless Chromium doesn't ask for the favicon itself.
  const width = await page.evaluate(async () => {
    const image = new Image()
    image.src = document.querySelector('link[rel="icon"]').href
    await image.decode()
    return image.naturalWidth
  })
  expect(width).toBeGreaterThan(0)
})

// These cause violations on purpose, so they start the page without `open`, which expects none.
test("blocks connections to another address, from the page and from PDF.js's worker", async ({ page, servers }) => {
  const elsewhere = await startElsewhere()
  const violations = policyViolations(page)
  // PDF.js stops its worker once a file is read. Keeping it lets the test try to connect from inside it.
  await page.addInitScript(() => (Worker.prototype.terminate = () => {}))
  const backend = await servers.backend({})
  await page.goto((await servers.page({ backendUrl: backend.url })).url)
  await page.getByLabel('Fill in from a Word or PDF file').setInputFiles(PDF)
  await expect(page.getByLabel('Your CV')).toHaveValue(new RegExp(NAME))
  expect(violations).toEqual([])

  expect(await page.evaluate(connect, `${elsewhere.url}page`)).toBe('blocked')
  const [worker] = page.workers()
  expect(worker.url()).toMatch(/^blob:/)
  expect(await worker.evaluate(connect, `${elsewhere.url}worker`)).toBe('blocked')
  // An image's address can carry text away too.
  await page.evaluate((url) => (new Image().src = url), `${elsewhere.url}image`)
  await expect.poll(() => violations.join('\n')).toContain(`${elsewhere.url}image`)

  // A worker loaded from a file would not take the policy, so none can be started.
  const refused = await page.evaluate(async () => {
    const violation = new Promise((resolve) =>
      document.addEventListener('securitypolicyviolation', (event) => resolve(event.effectiveDirective)),
    )
    try {
      new Worker('./favicon.svg')
    } catch {
      // Some browsers throw as well as reporting it.
    }
    return violation
  })
  expect(refused).toBe('worker-src')

  expect(elsewhere.requests).toEqual([])
  await elsewhere.stop()
})
