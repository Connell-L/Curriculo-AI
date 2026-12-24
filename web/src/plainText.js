import { finalCv } from './finalCv.js'

/** The tailored CV as plain text. */
export function toPlainText(result, accepted) {
  return finalCv(result, accepted)
    .map(({ heading, entries }) =>
      [heading, ...entries.map((entry) => [...entry.titles, ...entry.dates, ...entry.bullets].join('\n'))]
        .filter(Boolean)
        .join('\n\n'),
    )
    .join('\n\n')
}
