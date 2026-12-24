import { useEffect, useState } from 'react'
import { tailorCv } from './api.js'
import { toPlainText } from './plainText.js'

// The same limits as TailorController.
export const MAX_CV_LENGTH = 12_000
export const MAX_ADVERT_LENGTH = 8_000

export default function App() {
  const [cv, setCv] = useState('')
  const [advert, setAdvert] = useState('')
  const [loading, setLoading] = useState(false)
  const [result, setResult] = useState(null)
  const [error, setError] = useState('')

  const ready =
    cv.trim() && advert.trim() && cv.length <= MAX_CV_LENGTH && advert.length <= MAX_ADVERT_LENGTH

  async function submit(event) {
    event.preventDefault()
    setLoading(true)
    setResult(null)
    setError('')
    try {
      setResult(await tailorCv(cv, advert))
    } catch (e) {
      setError(e.message)
    } finally {
      setLoading(false)
    }
  }

  return (
    <main>
      <h1>Curriculo-AI</h1>
      <p>Tailor your CV to a job advert.</p>
      <p className="notice">Results are samples: no AI is connected yet, so your CV comes back unchanged.</p>

      <form onSubmit={submit}>
        <TextField label="Your CV" value={cv} onChange={setCv} max={MAX_CV_LENGTH} />
        <TextField label="Job advert" value={advert} onChange={setAdvert} max={MAX_ADVERT_LENGTH} />
        <button type="submit" disabled={!ready || loading}>
          Tailor my CV
        </button>
      </form>

      {loading && <Progress />}
      {error && (
        <p className="error" role="alert">
          {error}
        </p>
      )}
      {result && <Result result={result} />}
    </main>
  )
}

// No maxLength on the textarea: it would silently cut off pasted text.
function TextField({ label, value, onChange, max }) {
  const id = label.toLowerCase().replaceAll(' ', '-')
  const tooLong = value.length > max
  return (
    <div>
      <label htmlFor={id}>{label}</label>
      <textarea
        id={id}
        rows="10"
        value={value}
        onChange={(event) => onChange(event.target.value)}
        aria-invalid={tooLong}
        aria-describedby={`${id}-count`}
      />
      <p id={`${id}-count`} className={tooLong ? 'error' : 'count'}>
        {value.length.toLocaleString('en-GB')} / {max.toLocaleString('en-GB')} characters
        {tooLong && ' (too long)'}
      </p>
    </div>
  )
}

function Progress() {
  const [seconds, setSeconds] = useState(0)
  useEffect(() => {
    const timer = setInterval(() => setSeconds((s) => s + 1), 1000)
    return () => clearInterval(timer)
  }, [])

  return (
    <div role="status">
      <progress aria-label="Tailoring progress" />
      <p>
        Tailoring your CV… <span aria-hidden="true">{seconds}s</span>
      </p>
      {seconds >= 5 && <p>This is taking longer than usual. The server may be waking up.</p>}
    </div>
  )
}

// Everything from the server goes into the page as React text, never as HTML.
function Result({ result }) {
  const text = toPlainText(result)
  const [copyMessage, setCopyMessage] = useState('')

  async function copy() {
    try {
      await navigator.clipboard.writeText(text)
      setCopyMessage('Copied')
    } catch {
      setCopyMessage("Couldn't copy. Select the text and copy it yourself.")
    }
  }

  return (
    <section aria-labelledby="result-heading">
      <h2 id="result-heading">Your tailored CV</h2>
      <pre>{text}</pre>
      <button type="button" onClick={copy}>
        Copy as plain text
      </button>{' '}
      <span role="status">{copyMessage}</span>

      <Requirements title="Matched requirements" items={result.matched} />
      <Requirements title="Gaps" items={result.gaps} />
    </section>
  )
}

function Requirements({ title, items }) {
  return (
    <>
      <h3>{title}</h3>
      {items.length === 0 ? (
        <p>None listed.</p>
      ) : (
        <ul>
          {items.map((item, index) => (
            <li key={index}>{item}</li>
          ))}
        </ul>
      )}
    </>
  )
}
