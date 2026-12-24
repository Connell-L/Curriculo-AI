import { useEffect, useState } from 'react'
import { tailorCv, wakeBackend } from './api.js'
import { toPlainText } from './plainText.js'
import sample from './sample.json'

// The same limits as TailorController.
export const MAX_CV_LENGTH = 12_000
export const MAX_ADVERT_LENGTH = 8_000

export default function App() {
  const [cv, setCv] = useState('')
  const [advert, setAdvert] = useState('')
  const [loading, setLoading] = useState(false)
  const [result, setResult] = useState(null)
  const [error, setError] = useState('')
  const [aiMode, setAiMode] = useState(null)

  useEffect(() => {
    wakeBackend().then(setAiMode)
  }, [])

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
      <PrivacyNotice aiMode={aiMode} />
      <p>You can send up to 3 CVs a day (days start at midnight UTC), including ones that fail.</p>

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
      {result && <Result title="Your tailored CV" result={result} />}
      {!result && !loading && <Sample />}
    </main>
  )
}

// What happens to the user's text, told before they submit it. Until the backend has said which mode
// it is in, the wording has to be true in every mode.
function PrivacyNotice({ aiMode }) {
  if (aiMode === 'live' || aiMode === 'record') {
    return (
      <p className="notice">
        When you submit, your CV and job advert are sent to OpenRouter and an AI provider. The demo only asks for
        providers that don&apos;t train on your text or keep it.
      </p>
    )
  }
  if (aiMode === 'fake' || aiMode === 'replay') {
    return (
      <p className="notice">
        Results are samples: no AI is connected, so your text goes to this demo&apos;s server but not to an AI
        provider.{aiMode === 'fake' && ' Your CV comes back unchanged.'}
      </p>
    )
  }
  return (
    <p className="notice">
      Your CV and job advert go to this demo&apos;s server. If AI is connected, it sends them on to OpenRouter and an AI
      provider.
    </p>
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

// Shown until there is a result, so there is something to see while the backend wakes.
function Sample() {
  return (
    <>
      <p className="notice">
        Below is a saved sample for a made-up person, produced in fake mode. The added claim is planted, to show how
        claims are flagged.
      </p>
      <Result title="Sample result" result={sample} isSample />
    </>
  )
}

// Everything from the server goes into the page as React text, never as HTML.
function Result({ title, result, isSample = false }) {
  // The IDs of the flagged parts where the user chose the AI's version, or chose to keep their own.
  const [decisions, setDecisions] = useState({})
  const [copyMessage, setCopyMessage] = useState('')
  const accepted = new Set(Object.keys(decisions).filter((id) => decisions[id]))
  const text = toPlainText(result, accepted)

  function decide(id, accept) {
    setDecisions({ ...decisions, [id]: accept })
    setCopyMessage('')
  }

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
      <h2 id="result-heading">{title}</h2>
      {!result.aiCheckCompleted && !isSample && (
        <p className="warning" role="alert">
          This CV was only partly checked: the AI claim check didn&apos;t run. Read it carefully before you use it.
        </p>
      )}
      <Flagged result={result} decisions={decisions} onDecide={decide} />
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

// One item for each flagged part, however many flags it has.
function Flagged({ result: { sections, flags }, decisions, onDecide }) {
  const parts = sections
    .flatMap((section) => section.entries)
    .flatMap((entry) => [entry.qualification, entry.employer, entry.dates, ...entry.bullets])
    .filter((part) => part && flags.some((flag) => flag.partId === part.id))
  if (parts.length === 0) {
    return null
  }

  return (
    <>
      <h3>Check these changes</h3>
      <p>Until you accept a change, the CV below keeps your original wording.</p>
      <ul className="flagged">
        {parts.map((part, index) => (
          <li key={part.id}>
            <dl>
              <div>
                <dt>Your original</dt>
                <dd>{part.original || 'Nothing in your CV matches, so this is left out.'}</dd>
              </div>
              <div>
                <dt>AI&apos;s version</dt>
                <dd id={`change-${index}`}>{part.tailored}</dd>
              </div>
              <div>
                <dt>Why it&apos;s flagged</dt>
                {flags
                  .filter((flag) => flag.partId === part.id)
                  .map((flag, i) => (
                    <dd key={i}>
                      “{flag.claim}”: {flag.reason}
                    </dd>
                  ))}
              </div>
            </dl>
            {[
              ['Accept', true],
              ['Reject', false],
            ].map(([label, accept]) => (
              <button
                key={label}
                type="button"
                aria-pressed={decisions[part.id] === accept}
                aria-describedby={`change-${index}`}
                onClick={() => onDecide(part.id, accept)}
              >
                {label}
              </button>
            ))}
          </li>
        ))}
      </ul>
    </>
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
