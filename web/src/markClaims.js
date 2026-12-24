// So that "3" is found in "S3 for 3 teams" at the 3 that stands alone.
function wholeWordIndex(text, claim) {
  const letterOrDigit = /[\p{L}\d]/u
  for (let at = text.indexOf(claim); at >= 0; at = text.indexOf(claim, at + 1)) {
    if (!letterOrDigit.test(text[at - 1] ?? '') && !letterOrDigit.test(text[at + claim.length] ?? '')) {
      return at
    }
  }
  return -1
}

// Falls back to part of a word, such as "5" in "5x".
function findClaim(text, claim) {
  const at = wholeWordIndex(text, claim)
  return at >= 0 ? at : text.indexOf(claim)
}

/**
 * Splits text into pieces, marking the first place each flagged claim appears. A claim that isn't in the
 * text word for word is skipped, and so is one inside a longer claim, such as "5" in "a team of 5".
 */
export function markClaims(text, flags) {
  const ranges = []
  const claims = flags.map((flag) => flag.claim).filter(Boolean)
  for (const claim of claims.sort((a, b) => b.length - a.length)) {
    const start = findClaim(text, claim)
    const end = start + claim.length
    const covered = ranges.some((range) => wholeWordIndex(range.claim, claim) >= 0 || (start < range.end && end > range.start))
    if (start >= 0 && !covered) {
      ranges.push({ claim, start, end })
    }
  }

  const pieces = []
  let position = 0
  for (const { start, end } of ranges.sort((a, b) => a.start - b.start)) {
    pieces.push({ text: text.slice(position, start), marked: false }, { text: text.slice(start, end), marked: true })
    position = end
  }
  pieces.push({ text: text.slice(position), marked: false })
  return pieces.filter((piece) => piece.text)
}
