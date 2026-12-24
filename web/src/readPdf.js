// The legacy build works in browsers that are a few years old.
import { getDocument, GlobalWorkerOptions } from 'pdfjs-dist/legacy/build/pdf.mjs'
import workerUrl from 'pdfjs-dist/legacy/build/pdf.worker.min.mjs?url'

// A worker started from its file takes its rules from that file's HTTP headers, not from the page's content
// security policy, and GitHub Pages sends none. One started from a blob: URL takes the page's policy, so
// PDF.js can't connect anywhere the page can't. The blob holds the code itself, because importing the file
// from it would mean allowing workers from files too. The development server has no policy, and it adds
// imports to the file, which wouldn't work from a blob.
GlobalWorkerOptions.workerSrc = import.meta.env.PROD ? await workerFromBlob() : workerUrl

// Fetched as this module loads, so that a failure doesn't read as a bad PDF.
async function workerFromBlob() {
  const response = await fetch(workerUrl)
  if (!response.ok) {
    throw new Error('The PDF worker could not be loaded')
  }
  return URL.createObjectURL(new Blob([await response.text()], { type: 'text/javascript' }))
}

/** The text of a PDF, or null if it has more than `maxPages` pages. Throws if it can't be read. */
export async function readPdf(bytes, maxPages) {
  // Nothing is drawn, so its fonts aren't loaded into the page.
  const loading = getDocument({ data: bytes, disableFontFace: true, verbosity: 0 })
  try {
    const pdf = await loading.promise
    if (pdf.numPages > maxPages) {
      return null
    }
    const pages = []
    for (let number = 1; number <= pdf.numPages; number++) {
      const { items } = await (await pdf.getPage(number)).getTextContent()
      pages.push(items.map((item) => item.str + (item.hasEOL ? '\n' : '')).join(''))
    }
    return pages
      .join('\n')
      // Control characters, and the private characters that symbol fonts use for bullets and icons. Outside
      // those fonts they show as nothing or as a box.
      .replace(/[^\P{Cc}\n\t]|\p{Co}/gu, '')
      .replace(/^[^\S\n]+|[^\S\n]+$/gm, '')
      .replace(/\n{3,}/g, '\n\n')
      .trim()
  } finally {
    await loading.destroy()
  }
}
