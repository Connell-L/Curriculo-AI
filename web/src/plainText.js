/**
 * The tailored CV as plain text. A flagged part keeps its original wording, and is left out if it has
 * none, unless the user has accepted the AI's version.
 */
export function toPlainText({ sections, flags }, accepted = new Set()) {
  const flagged = new Set(flags.map((flag) => flag.partId))
  const wording = (part) => (flagged.has(part.id) && !accepted.has(part.id) ? part.original : part.tailored)

  return sections
    .map((section) => {
      const entries = section.entries.map((entry) =>
        [entry.qualification, entry.employer, entry.dates, ...entry.bullets]
          .filter(Boolean)
          .map(wording)
          .filter(Boolean)
          .join('\n'),
      )
      return [section.heading, ...entries].filter(Boolean).join('\n\n')
    })
    .join('\n\n')
}
