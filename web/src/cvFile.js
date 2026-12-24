const MAX_BYTES = 10_000_000
const MAX_PAGES = 30
const PASTE = 'Paste your CV instead.'
const NO_TEXT = `No text was found in this file. ${PASTE}`

/** Its message is written for the user. */
export class FileProblem extends Error {}

const DOCX = {
  load: async () => (await import('./readDocx.js')).readDocx,
  noText: NO_TEXT,
  check: 'Check the text in the box before you submit it, as the layout is lost.',
}
const PDF = {
  load: async () => (await import('./readPdf.js')).readPdf,
  noText: `No text was found in this PDF. It may be a scan, which is a picture of the text. ${PASTE}`,
  check: 'Check the text in the box before you submit it. Text from a PDF can come out jumbled, above all from columns.',
}

/**
 * Reads a CV's text from a file, in the browser: the file is never sent anywhere. Returns the text and a
 * message about it, or throws a FileProblem. Without `maxLength`, the text's length isn't checked.
 */
export async function readCvFile(file, maxLength) {
  const extension = file.name.split('.').pop().toLowerCase()
  if (extension === 'doc') {
    throw new FileProblem("This is an older Word file, which can't be read here. Save it as .docx and try again.")
  }
  const type = { docx: DOCX, pdf: PDF }[extension]
  if (!type) {
    throw new FileProblem('Choose a file with a name ending in .docx or .pdf, or paste your CV instead.')
  }
  if (file.size === 0) {
    throw new FileProblem(NO_TEXT)
  }
  if (file.size > MAX_BYTES) {
    throw new FileProblem(`This file is over 10 MB, which is too big to read. ${PASTE}`)
  }

  let read
  try {
    read = await type.load()
  } catch {
    // Offline, or the site has been updated since the page was opened.
    throw new FileProblem(
      "The part of this page that reads files couldn't be loaded. Check your connection, reload the page and try again, or paste your CV instead.",
    )
  }
  let text
  try {
    text = await read(new Uint8Array(await file.arrayBuffer()), MAX_PAGES)
  } catch {
    // Not logged: the error could quote the file.
    throw new FileProblem(
      "This file couldn't be read. It may be damaged or protected with a password. Try saving it again, or paste your CV instead.",
    )
  }
  if (text === null) {
    throw new FileProblem(`This PDF has more than ${MAX_PAGES} pages, which is too long for a CV. ${PASTE}`)
  }
  if (!text) {
    throw new FileProblem(type.noText)
  }

  const tooLong = text.length > maxLength
  const length = text.length.toLocaleString('en-GB')
  const message = tooLong
    ? `This CV is too long: ${length} characters, and the limit is ${maxLength.toLocaleString('en-GB')}. Shorten the text in the box.`
    : type.check
  return { text, message, tooLong }
}
