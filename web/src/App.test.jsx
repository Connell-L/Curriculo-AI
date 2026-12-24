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

function renderWithFetch(fetch) {
  vi.stubGlobal('fetch', fetch)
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
  [503, {}, 'The AI budget is used up'],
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
