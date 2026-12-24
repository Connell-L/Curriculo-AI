/**
 * Splits text into pieces, marking the first place each flagged claim appears. A claim that isn't in the
 * text word for word is skipped, and so is one inside a longer claim, such as "5" in "a team of 5".
 */
export function markClaims(text, flags) {
  const ranges = []
  const claims = flags.map((flag) => flag.claim).filter(Boolean)
  for (const claim of claims.sort((a, b) => b.length - a.length)) {
    const start = text.indexOf(claim)
    const end = start + claim.length
    const covered = ranges.some((range) => range.claim.includes(claim) || (start < range.end && end > range.start))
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
