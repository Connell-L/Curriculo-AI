import { expect, test } from 'vitest'
import { markClaims } from './markClaims.js'

const marked = (text, ...claims) =>
  markClaims(text, claims.map((claim) => ({ claim })))
    .map((piece) => (piece.marked ? `[${piece.text}]` : piece.text))
    .join('')

test.each([
  ['Led a team of 5 in 2015', ['5', 'a team of 5'], 'Led [a team of 5] in 2015'],
  ['Led Java work on AWS', ['AWS', 'Led'], '[Led] Java work on [AWS]'],
  ['Used S3 since 2015 with 3 teams and 5 people', ['3', '5'], 'Used S3 since 2015 with [3] teams and [5] people'],
  ['Led 3 teams of 30', ['3', '30'], 'Led [3] teams of [30]'],
  ['Made it 5x faster', ['5'], 'Made it [5]x faster'],
  ['Wrote tests', ['Managed'], 'Wrote tests'],
  ['Wrote tests', [''], 'Wrote tests'],
])('marks claims in "%s"', (text, claims, expected) => {
  expect(marked(text, ...claims)).toBe(expected)
})
