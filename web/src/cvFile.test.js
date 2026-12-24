import { strToU8, zipSync } from 'fflate'
import { expect, test } from 'vitest'
import { FileProblem, readCvFile } from './cvFile.js'

// Reading a PDF needs a real browser: see e2e/upload.e2e.js.

const W = 'xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" xmlns:r="urn:r" xmlns:mc="urn:mc"'
const REL = 'http://schemas.openxmlformats.org/officeDocument/2006/relationships'
const p = (...runs) => `<w:p>${runs.map((run) => `<w:r><w:t xml:space="preserve">${run}</w:t></w:r>`).join('')}</w:p>`

function docx(body, { headers = {}, files = {}, main = 'word/document.xml' } = {}) {
  const links = Object.keys(headers).map((id) => `<Relationship Id="${id}" Type="${REL}/header" Target="${id}.xml"/>`)
  const references = Object.keys(headers).map((id) => `<w:headerReference r:id="${id}"/>`)
  const parts = {
    '_rels/.rels': `<Relationships><Relationship Id="r1" Type="${REL}/officeDocument" Target="${main}"/></Relationships>`,
    [main]: `<w:document ${W}><w:body>${body}<w:sectPr>${references.join('')}</w:sectPr></w:body></w:document>`,
    [main.replace('word/', 'word/_rels/') + '.rels']: `<Relationships>${links.join('')}</Relationships>`,
    ...Object.fromEntries(Object.entries(headers).map(([id, xml]) => [`word/${id}.xml`, `<w:hdr ${W}>${xml}</w:hdr>`])),
    ...files,
  }
  return file(zipSync(Object.fromEntries(Object.entries(parts).map(([name, xml]) => [name, strToU8(xml)]))))
}

const file = (bytes, name = 'cv.docx') => ({ name, size: bytes.length, arrayBuffer: async () => bytes.slice().buffer })
const read = async (...args) => (await readCvFile(docx(...args))).text

test('reads paragraphs, tabs and line breaks, but not settings or HTML', async () => {
  const body =
    p('Sam ', 'Example &amp; Co') +
    '<w:p><w:pPr><w:tabs><w:tab w:val="left"/></w:tabs></w:pPr><w:r><w:t>Acme</w:t><w:tab/><w:t>2020</w:t><w:br/><w:t>Leeds</w:t></w:r></w:p>' +
    p('&lt;b&gt;bold&lt;/b&gt;')
  expect(await read(body)).toBe('Sam Example & Co\nAcme\t2020\nLeeds\n<b>bold</b>')
})

test('reads tables and text boxes once, in order', async () => {
  const box = (text) => `<w:txbxContent>${p(text)}</w:txbxContent>`
  const body =
    `<w:tbl><w:tr><w:tc>${p('Java')}</w:tc><w:tc>${p('SQL')}</w:tc></w:tr></w:tbl>` +
    `<w:p><w:r><w:t>Before</w:t><mc:AlternateContent><mc:Choice>${box('Boxed')}</mc:Choice><mc:Fallback>${box('Boxed')}</mc:Fallback></mc:AlternateContent></w:r></w:p>`
  expect(await read(body)).toBe('Java\nSQL\nBefore\nBoxed')
})

test('leaves out text that a tracked change deleted or moved', async () => {
  const body = `<w:p><w:del><w:r><w:delText>Led</w:delText></w:r></w:del><w:moveFrom><w:r><w:t>Old</w:t></w:r></w:moveFrom><w:ins><w:r><w:t>Helped</w:t></w:r></w:ins></w:p>`
  expect(await read(body)).toBe('Helped')
})

test('starts with the page headers, once each, wherever the main part is', async () => {
  const headers = { h1: p('Sam Example'), h2: p('Sam Example'), h3: p('sam@example.com') }
  expect(await read(p('Developer'), { headers, main: 'word/document2.xml' })).toBe(
    'Sam Example\n\nsam@example.com\n\nDeveloper',
  )
})

test('gives a too-long CV back to shorten', async () => {
  const { text, message, tooLong } = await readCvFile(docx(p('a'.repeat(12_001))), 12_000)
  expect(text).toHaveLength(12_001)
  expect(tooLong).toBe(true)
  expect(message).toContain('12,001 characters, and the limit is 12,000')
  expect((await readCvFile(docx(p('a'.repeat(12_000))), 12_000)).tooLong).toBe(false)
})

test("doesn't call a CV too long while the limit is unknown", async () => {
  const { message, tooLong } = await readCvFile(docx(p('a'.repeat(100_000))))
  expect(tooLong).toBe(false)
  expect(message).toContain('Check the text in the box')
})

test.each([
  ['an empty document', docx(p(' ')), 'No text was found'],
  ['an empty file', file(new Uint8Array()), 'No text was found'],
  ['a file that is not a Word file', file(strToU8('Sam Example')), "couldn't be read"],
  ['another kind of zip file', file(zipSync({ 'a.xml': strToU8('<a/>') })), "couldn't be read"],
  ['broken XML', docx('<w:p>'), "couldn't be read"],
  ['a file that unpacks to a huge one', docx('', { files: { 'a.xml': ' '.repeat(20_000_001) } }), "couldn't be read"],
  ['an older Word file', file(new Uint8Array(1), 'CV.DOC'), 'Save it as .docx'],
  ['another kind of file', file(new Uint8Array(1), 'cv.png'), 'ending in .docx or .pdf'],
  ['an empty PDF', file(new Uint8Array(), 'CV.PDF'), 'No text was found'],
  ['a huge file', { name: 'cv.docx', size: 10_000_001 }, 'over 10 MB'],
])('explains %s', async (_, input, message) => {
  const problem = await readCvFile(input).catch((e) => e)
  expect(problem).toBeInstanceOf(FileProblem)
  expect(problem.message).toContain(message)
})
