import { act, cleanup, fireEvent, render, screen } from '@testing-library/react'
import { afterEach, expect, test, vi } from 'vitest'
import App from './App.jsx'

// All CVs here are made up, and fetch is always mocked.
const part = (id, original, tailored = original) => ({ id, original, tailored })
const reply = {
  sections: [
    {
      heading: 'Experience',
      entries: [
        {
          employer: part('p1', 'Acme Ltd'),
          dates: part('p2', '2020 to 2023'),
          qualification: null,
          bullets: [
            part('p3', 'Helped maintain Java services', 'Led Java services'),
            part('p4', '', 'Managed a team'),
            part('p5', 'Wrote tests', 'Wrote <b>automated</b> tests'),
          ],
        },
      ],
    },
  ],
  matched: ['Java'],
  gaps: ['Kubernetes'],
  flags: [
    { partId: 'p3', claim: 'Led', reason: 'Not in the original' },
    { partId: 'p4', claim: 'Managed a team', reason: 'Not in the original' },
  ],
  aiCheckCompleted: true,
}

const expectedText = 'Experience\n\nAcme Ltd\n2020 to 2023\nHelped maintain Java services\nWrote <b>automated</b> tests'

afterEach(() => {
  cleanup()
  vi.unstubAllGlobals()
  vi.useRealTimers()
})

function respond(status, body) {
  return new Response(JSON.stringify(body), { status })
}

function type(label, value) {
  fireEvent.change(screen.getByLabelText(label), { target: { value } })
}

const submitButton = () => screen.getByRole('button', { name: 'Tailor my CV' })

async function submit() {
  type('Your CV', 'Helped maintain Java services')
  type('Job advert', 'Java developer')
  await act(async () => fireEvent.click(submitButton()))
}

// The wake-up call is answered separately, so that fetch only sees the tailoring calls.
function renderWithFetch(fetch, health = vi.fn().mockResolvedValue(respond(200, { status: 'ok' }))) {
  vi.stubGlobal('fetch', (url, options) => (url.endsWith('/api/health') ? health(url) : fetch(url, options)))
  render(<App />)
}

test('shows the limits and only allows input within them', () => {
  renderWithFetch(vi.fn())
  expect(screen.getByText('0 / 12,000 characters')).toBeTruthy()
  expect(screen.getByText('0 / 8,000 characters')).toBeTruthy()
  expect(submitButton().disabled).toBe(true)

  type('Your CV', 'a'.repeat(12_000))
  type('Job advert', 'a'.repeat(8_000))
  expect(submitButton().disabled).toBe(false)

  type('Your CV', 'a'.repeat(12_001))
  expect(screen.getByText('12,001 / 12,000 characters (too long)')).toBeTruthy()
  expect(submitButton().disabled).toBe(true)

  type('Your CV', 'a')
  type('Job advert', 'a'.repeat(8_001))
  expect(submitButton().disabled).toBe(true)

  type('Job advert', '   ')
  expect(submitButton().disabled).toBe(true)
})

test.each([
  ['live', 'sent to OpenRouter and an AI provider'],
  ['fake', 'not to an AI provider. Your CV comes back unchanged'],
  [undefined, 'If AI is connected, it sends them on to OpenRouter and an AI provider'],
])('says where the text goes before submitting (%s mode)', async (ai, notice) => {
  const health = vi.fn().mockResolvedValue(respond(200, { status: 'ok', ai }))
  await act(async () => renderWithFetch(vi.fn(), health))

  expect(document.querySelector('.notice').textContent).toContain(notice)
})

test('offers the saved sample when the budget is used up', async () => {
  renderWithFetch(vi.fn().mockResolvedValue(respond(503, {})))

  await submit()

  expect(screen.getByRole('alert').textContent).toContain('The saved sample below')
  expect(screen.getByRole('heading', { name: 'Sample result' })).toBeTruthy()
})

test('sends the input and shows the result, requirements and gaps', async () => {
  const fetch = vi.fn().mockResolvedValue(respond(200, reply))
  renderWithFetch(fetch)

  await submit()

  const [url, options] = fetch.mock.calls[0]
  expect(url).toBe('/api/tailor')
  expect(JSON.parse(options.body)).toEqual({ cv: 'Helped maintain Java services', advert: 'Java developer' })
  expect(screen.getByText('Java')).toBeTruthy()
  expect(screen.getByText('Kubernetes')).toBeTruthy()
  // Flagged parts keep the original wording, and HTML stays as text.
  expect(document.querySelector('pre').textContent).toBe(expectedText)
  expect(document.querySelector('pre').children).toHaveLength(0)
})

test('copies the result as plain text', async () => {
  const writeText = vi.fn().mockResolvedValue()
  vi.stubGlobal('navigator', { clipboard: { writeText } })
  renderWithFetch(vi.fn().mockResolvedValue(respond(200, reply)))

  await submit()
  await act(async () => fireEvent.click(screen.getByRole('button', { name: 'Copy as plain text' })))

  expect(writeText).toHaveBeenCalledWith(expectedText)
  expect(screen.getByText('Copied')).toBeTruthy()
})

test('shows progress during a slow run', async () => {
  vi.useFakeTimers()
  let finish
  renderWithFetch(vi.fn(() => new Promise((resolve) => (finish = resolve))))

  await submit()
  expect(screen.getByText(/Tailoring your CV/)).toBeTruthy()
  expect(submitButton().disabled).toBe(true)

  act(() => vi.advanceTimersByTime(5000))
  expect(screen.getByText(/may be waking up/)).toBeTruthy()

  await act(async () => finish(respond(200, reply)))
  expect(screen.queryByText(/Tailoring your CV/)).toBeNull()
  expect(submitButton().disabled).toBe(false)
})

test.each([
  [400, { detail: 'cv is required' }, 'cv is required'],
  [429, {}, "You've reached today's limit"],
  [502, {}, 'Tailoring failed'],
  [503, {}, 'reached its AI budget or daily limit'],
  [500, {}, 'Something went wrong'],
])('explains a %i response', async (status, body, message) => {
  renderWithFetch(vi.fn().mockResolvedValue(respond(status, body)))

  await submit()

  expect(screen.getByRole('alert').textContent).toContain(message)
  expect(submitButton().disabled).toBe(false)
})

test('explains a network failure', async () => {
  renderWithFetch(vi.fn().mockRejectedValue(new TypeError('Failed to fetch')))

  await submit()

  expect(screen.getByRole('alert').textContent).toContain("Couldn't reach the server")
})

// What the backend returned in fake mode with AI_FAKE_SCENARIO=false-claim.
const falseClaimReply = {
  sections: [
    {
      heading: 'CV',
      entries: [
        {
          employer: null,
          dates: null,
          qualification: null,
          bullets: [
            part('p1', 'Helped maintain Java services', 'Helped maintain Java services, leading a team of 5'),
            part('p2', 'Wrote unit tests'),
          ],
        },
      ],
    },
  ],
  matched: [],
  gaps: [],
  flags: [
    { partId: 'p1', claim: 'leading a team of 5', reason: "The original doesn't say this" },
    { partId: 'p1', claim: '5', reason: "This number isn't in your CV" },
  ],
  aiCheckCompleted: false,
}

const button = (name) => screen.getByRole('button', { name })
const preview = () => document.querySelector('pre').textContent
const originalCv = 'CV\n\nHelped maintain Java services\nWrote unit tests'
const aiCv = 'CV\n\nHelped maintain Java services, leading a team of 5\nWrote unit tests'

test('shows a flagged part with both versions and the reasons', async () => {
  renderWithFetch(vi.fn().mockResolvedValue(respond(200, falseClaimReply)))

  await submit()

  // One item, although the part has two flags.
  const items = document.querySelectorAll('.flagged li')
  expect(items).toHaveLength(1)
  expect([...items[0].querySelectorAll('dd')].map((dd) => dd.textContent)).toEqual([
    'Helped maintain Java services',
    'Helped maintain Java services, leading a team of 5',
    "“leading a team of 5”: The original doesn't say this",
    "“5”: This number isn't in your CV",
  ])
})

test('uses the AI version only for an accepted part, in the preview and the copy', async () => {
  const writeText = vi.fn().mockResolvedValue()
  vi.stubGlobal('navigator', { clipboard: { writeText } })
  renderWithFetch(vi.fn().mockResolvedValue(respond(200, falseClaimReply)))
  await submit()
  const copy = () => act(async () => fireEvent.click(button('Copy as plain text')))

  await copy()
  expect(writeText).toHaveBeenLastCalledWith(originalCv)

  fireEvent.click(button('Accept'))
  expect(button('Accept').getAttribute('aria-pressed')).toBe('true')
  expect(preview()).toBe(aiCv)
  expect(screen.queryByText('Copied')).toBeNull()
  await copy()
  expect(writeText).toHaveBeenLastCalledWith(aiCv)

  fireEvent.click(button('Reject'))
  expect(button('Reject').getAttribute('aria-pressed')).toBe('true')
  expect(button('Accept').getAttribute('aria-pressed')).toBe('false')
  await copy()
  expect(writeText).toHaveBeenLastCalledWith(originalCv)
})

test('adds a part with no original only if accepted', async () => {
  renderWithFetch(vi.fn().mockResolvedValue(respond(200, reply)))
  await submit()

  expect(screen.getByText('Nothing in your CV matches, so this is left out.')).toBeTruthy()
  fireEvent.click(screen.getAllByRole('button', { name: 'Accept' })[1])
  expect(preview()).toContain('Managed a team')
  expect(preview()).toContain('Helped maintain Java services')
})

test('warns only if the AI check did not run', async () => {
  const fetch = vi.fn().mockResolvedValueOnce(respond(200, falseClaimReply)).mockResolvedValueOnce(respond(200, reply))
  renderWithFetch(fetch)

  await submit()
  expect(screen.getByRole('alert').textContent).toContain('only partly checked')

  await submit()
  expect(screen.queryByRole('alert')).toBeNull()
})

test('shows the saved sample and wakes the backend without waiting for it', () => {
  const fetch = vi.fn()
  const health = vi.fn(() => new Promise(() => {}))
  renderWithFetch(fetch, health)

  expect(health).toHaveBeenCalledWith('/api/health')
  expect(fetch).not.toHaveBeenCalled()
  expect(screen.getByRole('heading', { name: 'Sample result' })).toBeTruthy()
  expect(preview()).toContain('Helped maintain Java services')
  expect(preview()).not.toContain('leading a team of 5')
  expect(screen.queryByRole('alert')).toBeNull()
})

test('replaces the sample with the result', async () => {
  renderWithFetch(vi.fn().mockResolvedValue(respond(200, reply)))

  fireEvent.click(button('Accept'))
  await submit()

  expect(screen.queryByRole('heading', { name: 'Sample result' })).toBeNull()
  // A choice made in the sample doesn't carry over.
  expect(preview()).toBe(expectedText)
})

test('keeps the sample if waking the backend and tailoring fail', async () => {
  const unreachable = vi.fn().mockRejectedValue(new TypeError('Failed to fetch'))
  renderWithFetch(unreachable, unreachable)

  await submit()

  expect(screen.getByRole('alert').textContent).toContain("Couldn't reach the server")
  expect(screen.getByRole('heading', { name: 'Sample result' })).toBeTruthy()
})
