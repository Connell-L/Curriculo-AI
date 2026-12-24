import { useEffect, useEffectEvent, useRef, useState } from 'react'
import { FileProblem, readCvFile } from './cvFile.js'

const holdsFiles = (event) => event.dataTransfer.types.includes('Files')

/**
 * Lets the user fill in the CV box from a file, which stays on their device. They can choose it, or drop
 * it anywhere on the field that this is in.
 */
export default function CvFile({ onText, maxLength }) {
  const [status, setStatus] = useState({ message: '' })
  const [dragging, setDragging] = useState(false)
  const latest = useRef(null)
  const root = useRef(null)
  const input = useRef(null)

  // Once the form is gone, because the user submitted it, a file still being read must not change the CV.
  useEffect(() => () => (latest.current = null), [])

  const isOverField = (event) => root.current.closest('.field').contains(event.target)

  // Dragged text is left to the browser. A file that misses the field is refused, or the browser would open
  // it in place of the page, and what the user had typed would be lost.
  const onDragOver = useEffectEvent((event) => {
    if (holdsFiles(event)) {
      event.preventDefault()
      const over = isOverField(event)
      event.dataTransfer.dropEffect = over ? 'copy' : 'none'
      setDragging(over)
    }
  })
  const onDragLeave = useEffectEvent((event) => {
    // Null when the pointer leaves the window.
    if (!event.relatedTarget) {
      setDragging(false)
    }
  })
  const onDrop = useEffectEvent((event) => {
    if (!holdsFiles(event)) {
      return
    }
    event.preventDefault()
    setDragging(false)
    const { files } = event.dataTransfer
    if (!isOverField(event) || files.length === 0) {
      return
    }
    if (files.length > 1) {
      // Also stops a file still being read from replacing this message.
      latest.current = null
      setStatus({ message: 'Drop one file at a time.', isError: true })
      return
    }
    // Shows the file's name, as choosing it does.
    input.current.files = files
    read(files[0])
  })
  useEffect(() => {
    const listeners = {
      dragover: (event) => onDragOver(event),
      dragleave: (event) => onDragLeave(event),
      drop: (event) => onDrop(event),
    }
    Object.entries(listeners).forEach(([type, listener]) => window.addEventListener(type, listener))
    return () => Object.entries(listeners).forEach(([type, listener]) => window.removeEventListener(type, listener))
  }, [])

  async function read(file) {
    latest.current = file
    setStatus({ message: 'Reading the file…' })
    let next
    let text
    try {
      const cv = await readCvFile(file, maxLength)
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
    <div ref={root} className={dragging ? 'cv-file dragging' : 'cv-file'}>
      <label htmlFor="cv-file">Fill in from a Word or PDF file</label>
      <input
        ref={input}
        id="cv-file"
        type="file"
        accept=".docx,.pdf"
        aria-describedby="cv-file-hint"
        // So that choosing the same file again, after changing it, reads it again.
        onClick={(event) => (event.target.value = '')}
        onChange={(event) => event.target.files[0] && read(event.target.files[0])}
      />
      <p id="cv-file-hint" className="hint">
        <span className="drop-hint">You can also drop the file on the box. </span>
        It replaces the text in the box. The file stays on your device: only the text is sent, when you submit.
      </p>
      <p role="status" className={status.isError ? 'error' : 'file-message'}>
        {status.message}
      </p>
    </div>
  )
}
