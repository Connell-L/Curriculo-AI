// Empty in development, where Vite forwards /api to the backend.
const API_URL = (import.meta.env.VITE_API_URL ?? '').replace(/\/$/, '')

const MESSAGES = {
  429: "You've reached today's limit. Please try again tomorrow.",
  502: 'Tailoring failed. Please try again.',
  503: "The AI budget is used up, so tailoring isn't available at the moment. Please try again later.",
}
const UNEXPECTED = 'Something went wrong. Please try again.'

/** Starts the backend if the free host has put it to sleep. */
export async function wakeBackend() {
  try {
    await fetch(`${API_URL}/api/health`)
  } catch {
    // Nothing to tell the user: tailoring reports its own errors.
  }
}

/** Returns the labelled CV, or throws an Error whose message can be shown to the user. */
export async function tailorCv(cv, advert) {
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
    return body
  }
  // A 400 says which input was wrong.
  if (response.status === 400) {
    throw new Error(body?.detail ?? 'Check your CV and advert, then try again.')
  }
  throw new Error(MESSAGES[response.status] ?? UNEXPECTED)
}
