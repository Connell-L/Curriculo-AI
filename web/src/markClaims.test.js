import { expect, test } from 'vitest'
import { markClaims } from './markClaims.js'

const marked = (text, ...claims) =>
  markClaims(text, claims.map((claim) => ({ claim })))
    .map((piece) => (piece.marked ? `[${piece.text}]` : piece.text))
    .join('')

test.each([
  ['Led a team of 5 in 2015', ['5', 'a team of 5'], 'Led [a team of 5] in 2015'],
  ['Led Java work on AWS', ['AWS', 'Led'], '[Led] Java work on [AWS]'],
  ['Wrote tests', ['Managed'], 'Wrote tests'],
  ['Wrote tests', [''], 'Wrote tests'],
])('marks claims in "%s"', (text, claims, expected) => {
  expect(marked(text, ...claims)).toBe(expected)
})
