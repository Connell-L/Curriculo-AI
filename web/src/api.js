// Empty in development, where Vite forwards /api to the backend.
const API_URL = (import.meta.env.VITE_API_URL ?? '').replace(/\/$/, '')

const MESSAGES = {
  429: "You've reached today's limit of 3 CVs. Please try again after midnight UTC.",
  502: 'Tailoring failed. Please try again.',
  503: "This demo has reached its AI budget or daily limit, so it can't tailor CVs at the moment. The saved sample below shows what a result looks like.",
}
const UNEXPECTED = 'Something went wrong. Please try again.'

/** Starts the backend if the free host has put it to sleep, and returns its AI mode, or null. */
export async function wakeBackend() {
  try {
    const response = await fetch(`${API_URL}/api/health`)
    return (await response.json()).ai ?? null
  } catch {
    // Nothing to tell the user: tailoring reports its own errors.
    return null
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
