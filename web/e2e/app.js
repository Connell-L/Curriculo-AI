import { test as base, expect } from '@playwright/test'
import { spawn } from 'node:child_process'
import { existsSync } from 'node:fs'
import { createServer } from 'node:http'
import { fileURLToPath } from 'node:url'
import { preview } from 'vite'

export { expect }

const path = (relative) => fileURLToPath(new URL(relative, import.meta.url))
const JAR = path('../../target/curriculo-ai-0.0.1-SNAPSHOT.jar')
const RECORDINGS = path('../../src/test/resources/recordings')
export const DIST = path('../dist')

// Every CV in these tests names this made-up person, so the tests can check that no CV is logged.
export const NAME = 'Sam Example'

/** The backend's settings for replay mode. The recordings are made up. */
export const REPLAY = {
  AI_MODE: 'replay',
  AI_MODEL: 'example/model',
  AI_CHECK_MODEL: 'example/check-model',
  AI_RECORDINGS_DIR: RECORDINGS,
}

/** Only the given settings apply, whatever is set in the shell. No test can reach the real OpenRouter. */
function environment(settings) {
  const inherited = Object.entries(process.env).filter(([name]) => !/^(AI|OPENROUTER|LIMITS|ALLOWED)_/.test(name))
  return { ...Object.fromEntries(inherited), OPENROUTER_URL: 'http://127.0.0.1:9/', PORT: '0', ...settings }
}

async function startBackend(settings) {
  if (!existsSync(JAR)) {
    throw new Error('Build the backend first: ./mvnw package')
  }
  const java = spawn('java', ['-jar', JAR], { env: environment(settings) })
  const exited = new Promise((resolve) => java.once('exit', resolve))
  const backend = {
    log: '',
    async stop() {
      java.kill()
      await exited
    },
  }
  const port = await new Promise((resolve, reject) => {
    const read = (data) => {
      backend.log += data
      const started = backend.log.match(/Tomcat started on port (\d+)/)
      if (started) {
        resolve(started[1])
      }
    }
    java.stdout.on('data', read)
    java.stderr.on('data', read)
    java.once('error', reject)
    exited.then(() => reject(new Error(`The backend didn't start:\n${backend.log}`)))
  })
  backend.url = `http://localhost:${port}`
  return backend
}

/** Serves a built page. With a backend, /api goes to it, so that the page and the API share an origin. */
async function servePage({ backendUrl, outDir = DIST, port = 0 }) {
  if (!existsSync(outDir)) {
    throw new Error('Build the page first: npm run build')
  }
  const server = await preview({
    configFile: false,
    logLevel: 'error',
    base: './',
    build: { outDir },
    preview: { port, strictPort: true, proxy: backendUrl ? { '/api': { target: backendUrl } } : {} },
  })
  return { url: `http://localhost:${server.httpServer.address().port}/`, stop: () => server.close() }
}

/**
 * A stand-in for OpenRouter. `reply(request, number)` returns the model's reply to each call: text, an
 * object to send as JSON, or `{ status }` for an error. `request.input` is the user's message.
 */
async function startOpenRouter(reply) {
  const requests = []
  const server = createServer(async (incoming, response) => {
    let text = ''
    for await (const chunk of incoming) {
      text += chunk
    }
    const body = JSON.parse(text)
    const request = { key: incoming.headers.authorization, body, input: JSON.parse(body.messages[1].content) }
    requests.push(request)
    const answer = reply(request, requests.length)
    if (answer.status) {
      response.writeHead(answer.status).end('{}')
      return
    }
    const content = typeof answer === 'string' ? answer : JSON.stringify(answer)
    response.end(
      JSON.stringify({
        choices: [{ message: { role: 'assistant', content } }],
        usage: { prompt_tokens: 3000, completion_tokens: 1000, cost: 0.0008 },
      }),
    )
  })
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve))
  return {
    requests,
    url: `http://127.0.0.1:${server.address().port}/`,
    stop: () => new Promise((resolve) => server.close(resolve).closeAllConnections()),
  }
}

export const test = base.extend({
  /** Starts the parts a test needs, and stops them afterwards. */
  servers: async ({}, use) => {
    const running = []
    const track = (start) => async (options) => {
      const server = await start(options)
      running.push(server)
      return server
    }
    await use({
      backend: track(startBackend),
      page: track(servePage),
      openRouter: track(startOpenRouter),
    })
    await Promise.all(running.map((server) => server.stop()))
    for (const { log } of running) {
      expect(log ?? '', 'no CV is logged').not.toContain(NAME)
    }
  },

  /** Opens the built page with a backend that has these settings. */
  open: async ({ page, servers }, use) => {
    const errors = []
    page.on('pageerror', (error) => errors.push(error))
    const violations = policyViolations(page)
    await use(async (settings = {}) => {
      const backend = await servers.backend(settings)
      const { url } = await servers.page({ backendUrl: backend.url })
      await page.goto(url)
    })
    expect(errors, 'no script fails on the page').toEqual([])
    expect(violations, 'the content security policy blocks nothing').toEqual([])
  },
})

/** Collects what the content security policy blocks. The browser reports each one in the console. */
export function policyViolations(page) {
  const violations = []
  page.on('console', (message) => {
    if (message.text().includes('Content Security Policy')) {
      violations.push(message.text())
    }
  })
  return violations
}

export async function submit(page, cv, advert = 'Java developer') {
  await page.getByLabel('Your CV').fill(cv)
  await page.getByLabel('Job advert').fill(advert)
  await page.getByRole('button', { name: 'Tailor my CV' }).click()
}

export const button = (page, name) => page.getByRole('button', { name })
export const resultHeading = (page) => page.getByRole('heading', { name: 'Your tailored CV' })
export const cvPreview = (page) => page.getByRole('article', { name: 'CV preview' })
export const runRows = (page) => page.locator('.run-details tbody tr')
