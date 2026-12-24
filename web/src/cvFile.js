import { MAX_CV_LENGTH } from './limits.js'

const MAX_BYTES = 10_000_000
const NO_TEXT = 'No text was found in this file. Paste your CV instead.'

/** Its message is written for the user. */
export class FileProblem extends Error {}

/**
 * Reads a CV's text from a file, in the browser: the file is never sent anywhere. Returns the text and a
 * message about it, or throws a FileProblem.
 */
export async function readCvFile(file) {
  if (/\.doc$/i.test(file.name)) {
    throw new FileProblem("This is an older Word file, which can't be read here. Save it as .docx and try again.")
  }
  if (!/\.docx$/i.test(file.name)) {
    throw new FileProblem('Choose a Word file with a name ending in .docx, or paste your CV instead.')
  }
  if (file.size === 0) {
    throw new FileProblem(NO_TEXT)
  }
  if (file.size > MAX_BYTES) {
    throw new FileProblem('This file is over 10 MB, which is too big to read. Paste your CV instead.')
  }

  let text
  try {
    const { readDocx } = await import('./readDocx.js')
    text = readDocx(new Uint8Array(await file.arrayBuffer()))
  } catch {
    // Not logged: the error could quote the file.
    throw new FileProblem(
      "This file couldn't be read. It may be damaged or protected with a password. Try saving it again as .docx, or paste your CV instead.",
    )
  }
  if (!text) {
    throw new FileProblem(NO_TEXT)
  }

  const length = text.length.toLocaleString('en-GB')
  const message =
    text.length > MAX_CV_LENGTH
      ? `This CV is too long: ${length} characters, and the limit is ${MAX_CV_LENGTH.toLocaleString('en-GB')}. Shorten the text below.`
      : 'Check the text below before you submit it, as the layout is lost.'
  return { text, message, tooLong: text.length > MAX_CV_LENGTH }
}
