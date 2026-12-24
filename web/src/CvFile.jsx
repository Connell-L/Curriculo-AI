import { useEffect, useRef, useState } from 'react'
import { FileProblem, readCvFile } from './cvFile.js'

/** Lets the user fill in the CV box from a file, which stays on their computer. */
export default function CvFile({ onText }) {
  const [status, setStatus] = useState({ message: '' })
  const latest = useRef(null)

  // Once the form is gone, because the user submitted it, a file still being read must not change the CV.
  useEffect(() => () => (latest.current = null), [])

  async function read(event) {
    const file = event.target.files[0]
    if (!file) {
      return
    }
    latest.current = file
    setStatus({ message: 'Reading the file…' })
    let next
    let text
    try {
      const cv = await readCvFile(file)
      text = cv.text
      next = { message: cv.message, isError: cv.tooLong }
    } catch (e) {
      next = { message: e instanceof FileProblem ? e.message : "This file couldn't be read.", isError: true }
    }
    // The user may have chosen another file in the meantime.
    if (latest.current === file) {
      setStatus(next)
      if (text) {
        onText(text)
      }
    }
  }

  return (
    <div className="cv-file">
      <label htmlFor="cv-file">Fill in from a Word or PDF file</label>
      <input
        id="cv-file"
        type="file"
        accept=".docx,.pdf"
        aria-describedby="cv-file-hint"
        // So that choosing the same file again, after changing it, reads it again.
        onClick={(event) => (event.target.value = '')}
        onChange={read}
      />
      <p id="cv-file-hint" className="hint">
        Replaces the text in the box. The file stays on your computer: only the text is sent, when you submit.
      </p>
      <p role="status" className={status.isError ? 'error' : 'file-message'}>
        {status.message}
      </p>
    </div>
  )
}
