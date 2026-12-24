/**
 * The limits from /api/health. Each is undefined if the backend didn't send a usable one, as an older
 * backend won't, so that the page never states or applies a number it made up.
 */
export function readLimits(sent) {
  const positive = (value) => (Number.isSafeInteger(value) && value > 0 ? value : undefined)
  return {
    cvsPerDay: positive(sent?.cvsPerVisitorPerDay),
    cvLength: positive(sent?.cvLength),
    advertLength: positive(sent?.advertLength),
  }
}

/** Such as "1 CV" or "3 CVs". */
export const cvCount = (count) => `${count.toLocaleString('en-GB')} ${count === 1 ? 'CV' : 'CVs'}`
