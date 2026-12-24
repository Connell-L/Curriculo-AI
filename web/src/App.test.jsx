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

function respond(status, body, headers) {
  return new Response(JSON.stringify(body), { status, headers })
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

const limits = { cvsPerVisitorPerDay: 3, cvLength: 12_000, advertLength: 8_000 }
const healthWith = (sent) => vi.fn().mockResolvedValue(respond(200, { status: 'ok', ai: 'fake', limits: sent }))
const smallPrint = () => document.querySelector('.small-print').textContent

// The wake-up call is answered separately, so that fetch only sees the tailoring calls.
function renderWithFetch(fetch, health = vi.fn().mockResolvedValue(respond(200, { status: 'ok' }))) {
  vi.stubGlobal('fetch', (url, options) => (url.endsWith('/api/health') ? health(url) : fetch(url, options)))
  render(<App />)
}

test("shows the backend's limits and only allows input within them", async () => {
  await act(async () => renderWithFetch(vi.fn(), healthWith(limits)))
  expect(smallPrint()).toContain('You can send up to 3 CVs a day')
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
  ['an older backend', vi.fn().mockResolvedValue(respond(200, { status: 'ok', ai: 'fake' }))],
  ['an unreachable backend', vi.fn().mockRejectedValue(new TypeError('Failed to fetch'))],
  ['a reply that is not JSON', vi.fn().mockResolvedValue(new Response('<p>Starting</p>'))],
  ['a null reply', vi.fn().mockResolvedValue(respond(200, null))],
  ['unusable limits', healthWith({ cvsPerVisitorPerDay: '3', cvLength: -1, advertLength: 1.5 })],
])('states and checks no limits with %s', async (_, health) => {
  await act(async () => renderWithFetch(vi.fn(), health))

  type('Your CV', 'a')
  type('Job advert', 'a'.repeat(100_000))
  expect(screen.getByText('1 character')).toBeTruthy()
  expect(screen.getByText('100,000 characters')).toBeTruthy()
  expect(smallPrint()).toContain('You can send a limited number of CVs a day')
  expect(submitButton().disabled).toBe(false)
})

test('checks text already in the boxes when the limits arrive, without losing focus', async () => {
  let wake
  const health = vi.fn(() => new Promise((resolve) => (wake = resolve)))
  renderWithFetch(vi.fn(), health)
  const box = screen.getByLabelText('Your CV')
  box.focus()
  type('Your CV', 'a'.repeat(11))
  type('Job advert', 'Java developer')
  expect(submitButton().disabled).toBe(false)

  await act(async () => wake(respond(200, { status: 'ok', limits: { ...limits, cvLength: 10 } })))

  expect(screen.getByText('11 / 10 characters (too long)')).toBeTruthy()
  expect(submitButton().disabled).toBe(true)
  expect(document.activeElement).toBe(box)
})

test('words a limit of 1 CV correctly, before and after reaching it', async () => {
  const fetch = vi.fn().mockResolvedValue(respond(429, {}))
  await act(async () => renderWithFetch(fetch, healthWith({ ...limits, cvsPerVisitorPerDay: 1 })))
  expect(smallPrint()).toContain('You can send up to 1 CV a day')

  await submit()

  expect(screen.getByRole('alert').textContent).toContain("today's limit of 1 CV.")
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

const GAPS_NOTE = "Your CV may still show some of these. We list any we couldn't confirm."

test('leaves out the note about gaps when none are listed', async () => {
  renderWithFetch(vi.fn().mockResolvedValue(respond(200, { ...reply, gaps: [] })))

  await submit()

  expect(screen.getByRole('heading', { name: 'Gaps or not confirmed' })).toBeTruthy()
  expect(screen.queryByText(GAPS_NOTE)).toBeNull()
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
  // A requirement listed here may be one the CV meets, so the page doesn't call them all gaps.
  expect(screen.getByRole('heading', { name: 'Gaps or not confirmed' })).toBeTruthy()
  expect(screen.getByText(GAPS_NOTE)).toBeTruthy()
  // HTML stays as text.
  expect(screen.getByText('Wrote <b>automated</b> tests')).toBeTruthy()
  expect(document.querySelector('.cv b')).toBeNull()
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

test('lists what was left out, as text, but never copies or prints it', async () => {
  const copy = stubClipboard()
  vi.stubGlobal('print', vi.fn())
  const leftOut = ['BSc Computer Science', 'Wrote <i>reports</i>']
  renderWithFetch(vi.fn().mockResolvedValue(respond(200, { ...reply, leftOut })))
  await submit()

  const panel = screen.getByRole('region', { name: 'Left out of this version' })
  expect([...panel.querySelectorAll('li')].map((li) => li.textContent)).toEqual(leftOut)
  expect(panel.querySelector('i')).toBeNull()
  expect(await copy()).toBe(expectedText)
  fireEvent.click(button('Save as PDF'))
  const printed = document.querySelector('.printed').textContent
  expect(printed).not.toContain('BSc')
  expect(printed).not.toContain('Left out')
})

test.each([
  ['nothing was left out', { ...reply, leftOut: [] }],
  ['an older backend says nothing', reply],
])('shows no left-out list if %s', async (_, body) => {
  renderWithFetch(vi.fn().mockResolvedValue(respond(200, body)))
  await submit()

  expect(screen.getByRole('heading', { name: 'Your tailored CV' })).toBeTruthy()
  expect(screen.queryByText('Left out of this version')).toBeNull()
})

test('shows progress during a slow run', async () => {
  vi.useFakeTimers()
  let finish
  renderWithFetch(vi.fn(() => new Promise((resolve) => (finish = resolve))))

  await submit()
  expect(screen.getByText(/Tailoring your CV/)).toBeTruthy()
  expect(screen.queryByRole('button', { name: 'Tailor my CV' })).toBeNull()
  expect(document.activeElement.textContent).toBe('Tailoring your CV')

  act(() => vi.advanceTimersByTime(5000))
  expect(screen.getByText(/may be waking up/)).toBeTruthy()

  await act(async () => finish(respond(200, reply)))
  expect(screen.queryByText(/Tailoring your CV/)).toBeNull()
  expect(document.activeElement.textContent).toBe('Your tailored CV')
})

test.each([
  [400, { detail: 'cv is required' }, 'cv is required'],
  [413, { detail: 'The request is too large' }, 'too large to send. Shorten them'],
  [429, {}, "You've reached today's limit on CVs."],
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
const cvText = () => document.querySelector('.cv').textContent

function stubClipboard() {
  const writeText = vi.fn().mockResolvedValue()
  vi.stubGlobal('navigator', { clipboard: { writeText } })
  return async () => {
    await act(async () => fireEvent.click(button('Copy as plain text')))
    return writeText.mock.lastCall[0]
  }
}
const originalCv = 'CV\n\nHelped maintain Java services\nWrote unit tests'
const aiCv = 'CV\n\nHelped maintain Java services, leading a team of 5\nWrote unit tests'

test('shows a flagged part with both versions and the reasons', async () => {
  renderWithFetch(vi.fn().mockResolvedValue(respond(200, falseClaimReply)))

  await submit()

  // One item, although the part has two flags.
  const items = document.querySelectorAll('.flagged')
  expect(items).toHaveLength(1)
  expect([...items[0].querySelectorAll('dd')].map((dd) => dd.textContent)).toEqual([
    'Helped maintain Java services',
    'Helped maintain Java services, leading a team of 5',
    "“leading a team of 5”: The original doesn't say this",
    "“5”: This number isn't in your CV",
  ])
  expect([...items[0].querySelectorAll('mark')].map((mark) => mark.textContent)).toEqual(['leading a team of 5'])
})

test('uses the AI version only for an accepted part, in the CV and the copy', async () => {
  const copy = stubClipboard()
  renderWithFetch(vi.fn().mockResolvedValue(respond(200, falseClaimReply)))
  await submit()

  expect(screen.getByText('1 flagged change left to check')).toBeTruthy()
  expect(await copy()).toBe(originalCv)

  fireEvent.click(button("Use AI's version"))
  expect(cvText()).toContain('leading a team of 5')
  expect(screen.getByText(/checked every flagged change/)).toBeTruthy()
  expect(screen.queryByText('Copied')).toBeNull()
  expect(await copy()).toBe(aiCv)

  // The decision can be changed, and keyboard focus isn't lost on the way.
  expect(document.activeElement).toBe(button('Change'))
  fireEvent.click(button('Change'))
  expect(button("Use AI's version").getAttribute('aria-pressed')).toBe('true')
  expect(document.activeElement).toBe(button('Keep mine'))
  fireEvent.click(button('Keep mine'))
  expect(cvText()).not.toContain('leading a team of 5')
  expect(await copy()).toBe(originalCv)
})

test('adds a part with no original only if accepted', async () => {
  const copy = stubClipboard()
  renderWithFetch(vi.fn().mockResolvedValue(respond(200, reply)))
  await submit()

  expect(screen.getByText('You have no original to keep here, so this is left out.')).toBeTruthy()
  fireEvent.click(button('Leave out'))
  expect(screen.getByText('Left out: Managed a team')).toBeTruthy()
  expect(await copy()).toBe(expectedText)

  fireEvent.click(button('Change'))
  fireEvent.click(button('Add it'))
  expect(await copy()).toBe(expectedText.replace('Wrote', 'Managed a team\nWrote'))
})

test('prints only the wording the user chose, and names the file', async () => {
  let titleInPrint
  const print = vi.fn(() => (titleInPrint = document.title))
  vi.stubGlobal('print', print)
  document.title = 'Curriculo-AI'
  renderWithFetch(vi.fn().mockResolvedValue(respond(200, falseClaimReply)))
  const printed = () => [...document.querySelectorAll('.printed :is(h2, li)')].map((item) => item.textContent)

  await submit()
  fireEvent.click(button('Save as PDF'))
  expect(print).toHaveBeenCalledOnce()
  expect(titleInPrint).toBe('Tailored CV')
  expect(printed()).toEqual(['CV', 'Helped maintain Java services', 'Wrote unit tests'])

  fireEvent(window, new Event('afterprint'))
  expect(document.title).toBe('Curriculo-AI')

  fireEvent.click(button("Use AI's version"))
  fireEvent.click(button('Save as PDF'))
  expect(printed()).toEqual(['CV', 'Helped maintain Java services, leading a team of 5', 'Wrote unit tests'])
})

test('shows a flagged employer or date, and marks unflagged rewording', async () => {
  const flags = ['p1', 'p2'].map((partId) => ({ partId, claim: 'x', reason: 'Changed' }))
  renderWithFetch(vi.fn().mockResolvedValue(respond(200, { ...reply, flags })))
  await submit()

  expect(document.querySelectorAll('.flagged')).toHaveLength(2)
  expect([...document.querySelectorAll('.cv .reworded')].map((e) => e.textContent)).toContain('Led Java services')
})

test('keeps the result and its decisions when going back to the form', async () => {
  renderWithFetch(vi.fn().mockResolvedValue(respond(200, falseClaimReply)))
  await submit()
  fireEvent.click(button("Use AI's version"))

  fireEvent.click(button('Tailor another CV'))
  expect(screen.getByLabelText('Your CV').value).toBe('Helped maintain Java services')
  expect(screen.queryByRole('heading', { name: 'Sample result' })).toBeNull()

  fireEvent.click(button('Back to your result'))
  expect(button('Change')).toBeTruthy()
})

test('warns only if the AI check did not run', async () => {
  const fetch = vi.fn().mockResolvedValueOnce(respond(200, falseClaimReply)).mockResolvedValueOnce(respond(200, reply))
  renderWithFetch(fetch)

  await submit()
  expect(screen.getByRole('alert').textContent).toContain('only partly checked')

  fireEvent.click(button('Tailor another CV'))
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
  expect(cvText()).toContain('Helped maintain Java services')
  expect(screen.queryByRole('alert')).toBeNull()
})

test("highlights the sample's false claim", () => {
  renderWithFetch(vi.fn())
  expect(document.querySelector('.cv mark').textContent).toBe('leading a team of 5')
})

test('asks before the user leaves only once there is something to lose', async () => {
  const leaves = () => window.dispatchEvent(new Event('beforeunload', { cancelable: true }))
  renderWithFetch(vi.fn().mockResolvedValue(respond(200, reply)))

  expect(leaves()).toBe(true)
  fireEvent.change(screen.getByLabelText('Job advert'), { target: { value: 'Java developer' } })
  expect(leaves()).toBe(false)
  fireEvent.change(screen.getByLabelText('Job advert'), { target: { value: '' } })
  expect(leaves()).toBe(true)

  await submit()
  expect(leaves()).toBe(false)
})

test('replaces the sample with the result', async () => {
  const copy = stubClipboard()
  renderWithFetch(vi.fn().mockResolvedValue(respond(200, reply)))

  fireEvent.click(button("Use AI's version"))
  await submit()

  expect(screen.queryByRole('heading', { name: 'Sample result' })).toBeNull()
  // A choice made in the sample doesn't carry over.
  expect(await copy()).toBe(expectedText)
})

test('keeps the sample if waking the backend and tailoring fail', async () => {
  const unreachable = vi.fn().mockRejectedValue(new TypeError('Failed to fetch'))
  renderWithFetch(unreachable, unreachable)

  await submit()

  expect(screen.getByRole('alert').textContent).toContain("Couldn't reach the server")
  expect(screen.getByRole('heading', { name: 'Sample result' })).toBeTruthy()
})

const call = (prompt, inputTokens, outputTokens, costUsd, timeMs) => ({
  prompt,
  model: 'example/model',
  inputTokens,
  outputTokens,
  costUsd,
  timeMs,
})
const rows = () =>
  [...document.querySelectorAll('.run-details tr')].slice(1).map((row) => [...row.cells].map((cell) => cell.textContent))

test('shows what every call used, including a retry, only if the backend sends it', async () => {
  const calls = [
    call('tailor-v1', null, null, null, 90_000),
    call('tailor-v1', 3000, 3500, 0.002055, 12_300),
    call('check-v1', 3000, 1000, 0.0008, 4000),
  ]
  const headers = { 'X-Run-Details': JSON.stringify({ mode: 'live', calls }) }
  const fetch = vi.fn().mockResolvedValueOnce(respond(200, reply, headers)).mockResolvedValueOnce(respond(200, reply))
  renderWithFetch(fetch)

  await submit()
  expect(screen.getByText(/Mode: live/)).toBeTruthy()
  expect(rows()).toEqual([
    ['tailor-v1', 'example/model', '?', '?', '90.0s', '?'],
    ['tailor-v1 (retry)', 'example/model', '3,000', '3,500', '12.3s', '$0.002055'],
    ['check-v1', 'example/model', '3,000', '1,000', '4.0s', '$0.0008'],
    ['Total', '', 'at least 6,000', 'at least 4,500', '106.3s', 'at least $0.002855'],
  ])

  fireEvent.click(button('Tailor another CV'))
  await submit()
  expect(screen.queryByText('Run details')).toBeNull()
})

test('shows what a failed run used', async () => {
  const calls = [call('tailor', null, null, 0, 0), call('tailor', null, null, 0, 0)]
  const headers = { 'X-Run-Details': JSON.stringify({ mode: 'fake', calls }) }
  renderWithFetch(vi.fn().mockResolvedValue(respond(502, {}, headers)))

  await submit()

  expect(screen.getByRole('alert').textContent).toContain('Tailoring failed')
  expect(rows()).toHaveLength(3)
  expect(rows()[2]).toEqual(['Total', '', 'none', 'none', '0.0s', '$0'])
})
