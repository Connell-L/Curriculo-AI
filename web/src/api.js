import { cvCount, readLimits } from './limits.js'

// Empty in development, where Vite forwards /api to the backend.
const API_URL = (import.meta.env.VITE_API_URL ?? '').replace(/\/$/, '')

const MESSAGES = {
  413: 'Your CV and job advert are too large to send. Shorten them and try again.',
  502: 'Tailoring failed. Please try again.',
  503: "This demo has reached its AI budget or daily limit, so it can't tailor CVs at the moment. The saved sample below shows what a result looks like.",
}
const UNEXPECTED = 'Something went wrong. Please try again.'

/**
 * Starts the backend if the free host has put it to sleep, and returns its AI mode, or null, and its
 * limits.
 */
export async function wakeBackend() {
  try {
    const response = await fetch(`${API_URL}/api/health`)
    const health = await response.json()
    return { aiMode: health.ai ?? null, limits: readLimits(health.limits) }
  } catch {
    // Nothing to tell the user: tailoring reports its own errors.
    return { aiMode: null, limits: readLimits() }
  }
}

/**
 * Returns the labelled CV as `result`, or throws an Error whose message can be shown to the user. Both
 * have a `run`, which is null unless the backend was started with AI_RUN_DETAILS=true. `cvsPerDay` is
 * the daily limit, if known.
 */
export async function tailorCv(cv, advert, cvsPerDay) {
  let response
  try {
    response = await fetch(`${API_URL}/api/tailor`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ cv, advert }),
    })
  } catch {
    throw new Error("Couldn't reach the server. Check your connection and try again.")
  }
  const body = await response.json().catch(() => null)
  if (response.ok && body) {
    return { result: body, run: runDetails(response) }
  }
  const error = new Error(errorMessage(response.status, body, cvsPerDay))
  error.run = runDetails(response)
  throw error
}

function errorMessage(status, body, cvsPerDay) {
  // A 400 says which input was wrong.
  if (status === 400) {
    return body?.detail ?? 'Check your CV and advert, then try again.'
  }
  if (status === 429) {
    const limit = cvsPerDay ? `limit of ${cvCount(cvsPerDay)}` : 'limit on CVs'
    return `You've reached today's ${limit}. Please try again after midnight UTC.`
  }
  return MESSAGES[status] ?? UNEXPECTED
}

// A failed run can cost money too, so this is in a header, which every response can have.
function runDetails(response) {
  const header = response.headers.get('X-Run-Details')
  return header && JSON.parse(header)
}
