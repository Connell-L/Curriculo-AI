/**
 * The CV as the user will use it, in the order it is written out. A flagged part keeps its original
 * wording, and is left out if it has none, unless the user has accepted the AI's version.
 */
export function finalCv({ sections, flags }, accepted = new Set()) {
  const flagged = new Set(flags.map((flag) => flag.partId))
  const wording = (part) => (flagged.has(part.id) && !accepted.has(part.id) ? part.original : part.tailored)
  const wordings = (parts) => parts.filter(Boolean).map(wording).filter(Boolean)

  return sections.map((section) => ({
    heading: section.heading,
    entries: section.entries.map((entry) => ({
      titles: wordings([entry.qualification, entry.employer]),
      dates: wordings([entry.dates]),
      bullets: wordings(entry.bullets),
    })),
  }))
}
