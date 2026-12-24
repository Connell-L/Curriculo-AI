import { strToU8, zipSync } from 'fflate'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { cvPreview, expect, NAME, resultHeading, submit, test } from './app.js'

// Made up, and saved by LibreOffice.
const sample = (extension) => fileURLToPath(new URL(`files/sam-example.${extension}`, import.meta.url))
const sampleLines = (contact, job) => [
  contact,
  'Experience',
  ...job,
  'Helped maintain Java services',
  'Wrote unit tests for the café’s Łódź orders',
  'Education',
  'BSc Computer Science, 2019',
]
const lines = async (box) => (await box.inputValue()).split('\n').filter(Boolean)

for (const [extension, message, expected] of [
  [
    'docx',
    'as the layout is lost',
    // The job is in a table, and each cell gets its own line.
    sampleLines(`${NAME}\tsam@example.com`, ['Acme Ltd', 'Jan 2020 to Mar 2023']),
  ],
  [
    'pdf',
    'can come out jumbled',
    sampleLines(`${NAME} sam@example.com`, ['Acme Ltd Jan 2020 to Mar 2023']),
  ],
]) {
  test(`reads a .${extension} into the CV box without sending it`, async ({ page, open }) => {
    await open()
    const box = page.getByLabel('Your CV')
    await box.fill('Old text')
    const requests = []
    page.on('request', (request) => requests.push(`${request.method()} ${request.url()}`))

    await page.getByLabel('Fill in from a Word or PDF file').setInputFiles(sample(extension))

    await expect(page.getByText(message)).toBeVisible()
    expect(await lines(box)).toEqual(expected)
    // Only the page's own files are fetched: the code that reads the file, and fonts. A blob: address is
    // the page's own memory, which is where PDF.js's worker is started from.
    const asset = /^GET (http:\/\/localhost:\d+\/assets\/[\w.-]+\.(m?js|woff2)|blob:http:\/\/localhost:\d+\/[\w-]+)$/
    expect(requests.filter((request) => !asset.test(request))).toEqual([])

    await submit(page, `${await box.inputValue()}\nAdded by hand`)
    await expect(resultHeading(page)).toBeVisible()
    await expect(cvPreview(page).getByRole('listitem')).toHaveCount(expected.length + 1)
  })
}

test('explains a Word file it cannot use, and keeps the text in the box', async ({ page, open }) => {
  await open()
  await expect(page.getByText('/ 12,000 characters')).toBeVisible()
  const box = page.getByLabel('Your CV')
  const choose = (name, buffer) =>
    page.getByLabel('Fill in from a Word or PDF file').setInputFiles({ name, mimeType: 'application/octet-stream', buffer })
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

test('explains a PDF it cannot use, and keeps the text in the box', async ({ page, context, open }) => {
  await open()
  await expect(page.getByText('/ 12,000 characters')).toBeVisible()
  const box = page.getByLabel('Your CV')
  const input = page.getByLabel('Fill in from a Word or PDF file')
  const choose = (buffer) => input.setInputFiles({ name: 'cv.pdf', mimeType: 'application/pdf', buffer })
  const maker = await context.newPage()
  const pdf = async (html) => {
    await maker.setContent(html)
    return maker.pdf()
  }
  await box.fill(NAME)

  await choose(Buffer.from('not a PDF'))
  await expect(page.getByText("This file couldn't be read.")).toBeVisible()
  // A scan: a picture, with no text.
  await choose(await pdf('<svg width="300" height="300"><rect width="300" height="300" /></svg>'))
  await expect(page.getByText('It may be a scan')).toBeVisible()
  // Made with the password "secret".
  await input.setInputFiles(fileURLToPath(new URL('files/protected.pdf', import.meta.url)))
  await expect(page.getByText('protected with a password')).toBeVisible()
  await choose(await pdf('<p style="break-after: page">Page</p>'.repeat(31)))
  await expect(page.getByText('more than 30 pages')).toBeVisible()
  await expect(box).toHaveValue(NAME)

  await choose(await pdf('<p>Wrote unit tests</p>'.repeat(800)))
  await expect(page.getByText('This CV is too long')).toBeVisible()
  await expect(box).toHaveValue(/^Wrote unit tests\nWrote unit tests\n/)
})

// What the page gets when files are dragged from the computer. Returns whether the page handled the event:
// if it didn't, the browser would open the file in place of the page.
async function drag(type, target, names) {
  const files = names.map((name) => ({ name, base64: readFileSync(sample(name.split('.').pop())).toString('base64') }))
  return target.evaluate(
    (element, { type, files }) => {
      const dataTransfer = new DataTransfer()
      for (const { name, base64 } of files) {
        dataTransfer.items.add(new File([Uint8Array.from(atob(base64), (c) => c.charCodeAt(0))], name))
      }
      return !element.dispatchEvent(new DragEvent(type, { bubbles: true, cancelable: true, dataTransfer }))
    },
    { type, files },
  )
}

for (const name of ['cv.docx', 'cv.pdf']) {
  test(`reads ${name} when it is dropped on the CV box`, async ({ page, open }) => {
    await open()
    const box = page.getByLabel('Your CV')

    expect(await drag('dragover', box, [name])).toBe(true)
    await expect(box).toHaveCSS('outline-style', 'dashed')
    expect(await drag('drop', box, [name])).toBe(true)

    await expect(box).toHaveValue(/^Sam Example\ssam@example\.com\n[^]*BSc Computer Science, 2019$/)
    await expect(box).not.toHaveCSS('outline-style', 'dashed')
    await expect(page.getByLabel('Fill in from a Word or PDF file')).toHaveValue(new RegExp(`${name}$`))
  })
}

test('ignores a file dropped anywhere else, and more than one file', async ({ page, open }) => {
  await open()
  const box = page.getByLabel('Your CV')
  const advert = page.getByLabel('Job advert')
  await box.fill(NAME)

  for (const target of [advert, page.locator('body')]) {
    expect(await drag('dragover', target, ['cv.docx'])).toBe(true)
    await expect(box).not.toHaveCSS('outline-style', 'dashed')
    expect(await drag('drop', target, ['cv.docx'])).toBe(true)
  }
  await expect(page.getByText('Reading the file…')).toHaveCount(0)
  await expect(advert).toHaveValue('')

  await drag('drop', box, ['cv.docx', 'cv.pdf'])
  await expect(page.getByText('Drop one file at a time.')).toBeVisible()
  await expect(box).toHaveValue(NAME)

  // Dragged text still works as usual.
  expect(await drag('drop', box, [])).toBe(false)
})

test("doesn't blame the file if the code for reading it can't be loaded", async ({ page, open }) => {
  await open()
  await page.route('**/assets/read*.js', (route) => route.abort())

  await page.getByLabel('Fill in from a Word or PDF file').setInputFiles(sample('docx'))

  await expect(page.getByText("The part of this page that reads files couldn't be loaded.")).toBeVisible()
})

test('a file still being read does not replace a CV that has been submitted', async ({ page, open }) => {
  await open()
  let load
  const held = new Promise((resolve) => (load = resolve))
  await page.route('**/assets/readDocx*.js', async (route) => {
    await held
    await route.continue()
  })
  const loaded = page.waitForResponse('**/assets/readDocx*.js')

  await page.getByLabel('Fill in from a Word or PDF file').setInputFiles(sample('docx'))
  await expect(page.getByText('Reading the file…')).toBeVisible()
  await submit(page, NAME)
  await expect(resultHeading(page)).toBeVisible()
  load()
  await (await loaded).finished()
  await page.getByRole('button', { name: 'Tailor another CV' }).click()

  // Long enough for the file to have been read.
  await page.waitForTimeout(500)
  await expect(page.getByLabel('Your CV')).toHaveValue(NAME)
})

function longDocx() {
  const files = {
    '_rels/.rels': '<Relationships><Relationship Id="r1" Type="x/officeDocument" Target="word/document.xml"/></Relationships>',
    'word/document.xml': `<w:document xmlns:w="w"><w:p><w:t>${'a'.repeat(13_000)}</w:t></w:p></w:document>`,
  }
  return Buffer.from(zipSync(Object.fromEntries(Object.entries(files).map(([name, xml]) => [name, strToU8(xml)]))))
}
