import { strToU8, zipSync } from 'fflate'
import { fileURLToPath } from 'node:url'
import { cvPreview, expect, NAME, resultHeading, submit, test } from './app.js'

// Made up, and saved by LibreOffice.
const sample = (extension) => fileURLToPath(new URL(`files/sam-example.${extension}`, import.meta.url))
const SAMPLE_LINES = [
  `${NAME}\tsam@example.com`,
  'Experience',
  'Acme Ltd',
  'Jan 2020 to Mar 2023',
  'Helped maintain Java services',
  'Wrote unit tests for the café’s Łódź orders',
  'Education',
  'BSc Computer Science, 2019',
]
const lines = async (box) => (await box.inputValue()).split('\n').filter(Boolean)

test('reads a Word file into the CV box without sending it', async ({ page, open }) => {
  await open()
  const box = page.getByLabel('Your CV')
  await box.fill('Old text')
  const requests = []
  page.on('request', (request) => requests.push(`${request.method()} ${request.url()}`))

  await page.getByLabel('Fill in from a Word file').setInputFiles(sample('docx'))

  await expect(page.getByText('Check the text below before you submit it')).toBeVisible()
  expect(await lines(box)).toEqual(SAMPLE_LINES)
  // Only the page's own files are fetched: the code that reads the file, and fonts.
  expect(requests.filter((request) => !/^GET http:\/\/localhost:\d+\/assets\/[\w-]+\.(js|woff2)$/.test(request))).toEqual([])

  await submit(page, `${await box.inputValue()}\nAdded by hand`)
  await expect(resultHeading(page)).toBeVisible()
  await expect(cvPreview(page).getByRole('listitem')).toHaveCount(SAMPLE_LINES.length + 1)
})

test('explains a Word file it cannot use, and keeps the text in the box', async ({ page, open }) => {
  await open()
  const box = page.getByLabel('Your CV')
  const choose = (name, buffer) =>
    page.getByLabel('Fill in from a Word file').setInputFiles({ name, mimeType: 'application/octet-stream', buffer })
  await box.fill(NAME)

  await choose('cv.docx', Buffer.from('not a Word file'))
  await expect(page.getByText("This file couldn't be read.")).toBeVisible()
  await choose('cv.docx', Buffer.alloc(0))
  await expect(page.getByText('No text was found in this file.')).toBeVisible()
  await expect(box).toHaveValue(NAME)

  await page.getByLabel('Job advert').fill('Java developer')
  await choose('cv.docx', longDocx())
  await expect(page.getByText('This CV is too long: 13,000 characters')).toBeVisible()
  await expect(box).toHaveValue('a'.repeat(13_000))
  await expect(page.getByRole('button', { name: 'Tailor my CV' })).toBeDisabled()
})

function longDocx() {
  const files = {
    '_rels/.rels': '<Relationships><Relationship Id="r1" Type="x/officeDocument" Target="word/document.xml"/></Relationships>',
    'word/document.xml': `<w:document xmlns:w="w"><w:p><w:t>${'a'.repeat(13_000)}</w:t></w:p></w:document>`,
  }
  return Buffer.from(zipSync(Object.fromEntries(Object.entries(files).map(([name, xml]) => [name, strToU8(xml)]))))
}
