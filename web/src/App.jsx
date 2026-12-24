import { useEffect, useId, useRef, useState } from 'react'
import { flushSync } from 'react-dom'
import { tailorCv, wakeBackend } from './api.js'
import CvFile from './CvFile.jsx'
import { MAX_ADVERT_LENGTH, MAX_CV_LENGTH } from './limits.js'
import { markClaims } from './markClaims.js'
import PrintedCv from './PrintedCv.jsx'
import RunDetails from './RunDetails.jsx'
import { toPlainText } from './plainText.js'
import sample from './sample.json'

export default function App() {
  const [cv, setCv] = useState('')
  const [advert, setAdvert] = useState('')
  const [loading, setLoading] = useState(false)
  const [result, setResult] = useState(null)
  // Going back to the form keeps the result, as each visitor only gets a few a day.
  const [showResult, setShowResult] = useState(false)
  const [error, setError] = useState('')
  // Development only: null unless the backend sends it.
  const [run, setRun] = useState(null)
  const [aiMode, setAiMode] = useState(null)

  useEffect(() => {
    wakeBackend().then(setAiMode)
  }, [])

  // Reloading or leaving loses everything, as nothing is stored, and each visitor only gets a few results a day.
  const hasWork = Boolean(cv.trim() || advert.trim() || result)
  useEffect(() => {
    if (!hasWork) {
      return
    }
    // The browser asks the user to confirm, in its own words.
    const ask = (event) => event.preventDefault()
    window.addEventListener('beforeunload', ask)
    return () => window.removeEventListener('beforeunload', ask)
  }, [hasWork])

  const ready =
    cv.trim() && advert.trim() && cv.length <= MAX_CV_LENGTH && advert.length <= MAX_ADVERT_LENGTH

  async function submit(event) {
    event.preventDefault()
    setLoading(true)
    setResult(null)
    setError('')
    setRun(null)
    try {
      const reply = await tailorCv(cv, advert)
      setResult(reply.result)
      setRun(reply.run)
      setShowResult(true)
    } catch (e) {
      setShowResult(false)
      setError(e.message)
      setRun(e.run ?? null)
    } finally {
      setLoading(false)
    }
  }

  return (
    <div className="page">
      <header className="top">
        <span className="brand">Curriculo-AI</span>
        <a href="https://github.com/Connell-L/Curriculo-AI">Source on GitHub</a>
      </header>
      <main>
        {loading && <Progress />}

        {!loading && !showResult && (
          <>
            <h1>Tailor your CV to a job advert, and check what changed</h1>
            <p className="intro">
              AI rewords your CV for one job. Claims your original doesn&apos;t support are flagged for you to decide on.
              It won&apos;t catch them all, so read the result before you use it.
            </p>
            {error && (
              <p className="error-box" role="alert">
                {error}
              </p>
            )}
            {result && (
              <button type="button" className="secondary" onClick={() => setShowResult(true)}>
                Back to your result
              </button>
            )}
            <form onSubmit={submit}>
              <div className="fields">
                <TextField label="Your CV" value={cv} onChange={setCv} max={MAX_CV_LENGTH}>
                  <CvFile onText={setCv} />
                </TextField>
                <TextField label="Job advert" value={advert} onChange={setAdvert} max={MAX_ADVERT_LENGTH} />
              </div>
              <div className="submit">
                <button type="submit" disabled={!ready}>
                  Tailor my CV
                </button>
                <div className="small-print">
                  <PrivacyNotice aiMode={aiMode} />
                  <p>You can send up to 3 CVs a day (days start at midnight UTC), including ones that fail.</p>
                </div>
              </div>
            </form>
            {!result && <Result title="Sample result" result={sample} isSample />}
          </>
        )}

        {result && (
          <div hidden={!showResult}>
            <Result title="Your tailored CV" result={result} onStartAgain={() => setShowResult(false)} />
          </div>
        )}
        {run && <RunDetails run={run} />}
      </main>
    </div>
  )
}

// What happens to the user's text, told before they submit it. Until the backend has said which mode
// it is in, the wording has to be true in every mode.
function PrivacyNotice({ aiMode }) {
  if (aiMode === 'live' || aiMode === 'record') {
    return (
      <p className="notice">
        When you submit, your CV and job advert are sent to OpenRouter and an AI provider. The demo only asks for
        providers that don&apos;t train on your text, but OpenRouter or the provider may keep some text to check for
        abuse.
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
function TextField({ label, value, onChange, max, children }) {
  const id = label.toLowerCase().replaceAll(' ', '-')
  const tooLong = value.length > max
  return (
    <div className="field">
      <label htmlFor={id}>{label}</label>
      <textarea
        id={id}
        value={value}
        onChange={(event) => onChange(event.target.value)}
        aria-invalid={tooLong}
        aria-describedby={`${id}-count`}
      />
      <p id={`${id}-count`} className={tooLong ? 'error' : 'count'}>
        {value.length.toLocaleString('en-GB')} / {max.toLocaleString('en-GB')} characters
        {tooLong && ' (too long)'}
      </p>
      {children}
    </div>
  )
}

function Progress() {
  const heading = useFocusOnMount()
  const [seconds, setSeconds] = useState(0)
  useEffect(() => {
    const timer = setInterval(() => setSeconds((s) => s + 1), 1000)
    return () => clearInterval(timer)
  }, [])

  return (
    <>
      <div className="progress-heading">
        <h1 ref={heading} tabIndex={-1}>
          Tailoring your CV
        </h1>
        <span className="elapsed" aria-hidden="true">
          {seconds}s
        </span>
      </div>
      <div className="bar" aria-hidden="true" />
      <p className="intro" role="status">
        {seconds >= 5 && 'This is taking longer than usual. The server may be waking up.'}
      </p>
      <section className="panel" aria-labelledby="how-to-read">
        <h2 id="how-to-read">How to read your result</h2>
        <dl className="key">
          <div>
            <dt>
              <mark>Highlighted</mark>
            </dt>
            <dd>A claim your CV may not support. You choose your wording or the AI&apos;s.</dd>
          </div>
          <div>
            <dt>
              <span className="reworded">Dotted underline</span>
            </dt>
            <dd>AI&apos;s wording. Still worth reading, even if it isn&apos;t flagged.</dd>
          </div>
          <div>
            <dt>Plain text</dt>
            <dd>Your own words, unchanged.</dd>
          </div>
        </dl>
      </section>
    </>
  )
}

// Moves keyboard and screen reader users to a new view's heading, since the button they used is gone.
function useFocusOnMount(enabled = true) {
  const ref = useRef(null)
  useEffect(() => {
    if (enabled) {
      ref.current.focus()
    }
  }, [enabled])
  return ref
}

// Everything from the server goes into the page as React text, never as HTML.
function Result({ title, result, onStartAgain, isSample = false }) {
  const id = useId()
  const heading = useFocusOnMount(!isSample)
  // The IDs of the flagged parts where the user chose the AI's version, or chose to keep their own.
  const [decisions, setDecisions] = useState({})
  const [message, setMessage] = useState('')
  const [printed, setPrinted] = useState(false)
  const accepted = new Set(Object.keys(decisions).filter((partId) => decisions[partId]))
  const flaggedIds = new Set(result.flags.map((flag) => flag.partId))
  const left = [...flaggedIds].filter((partId) => decisions[partId] === undefined).length
  const Heading = isSample ? 'h2' : 'h1'

  function decide(partId, accept) {
    setDecisions({ ...decisions, [partId]: accept })
    setMessage('')
  }

  async function copy() {
    try {
      await navigator.clipboard.writeText(toPlainText(result, accepted))
      setMessage('Copied')
    } catch {
      setMessage("Couldn't copy. Select the text and copy it yourself.")
    }
  }

  function savePdf() {
    // The printed CV must be on the page before the print window opens.
    flushSync(() => {
      setPrinted(true)
      setMessage('In the print window, choose to save as a PDF.')
    })
    // Browsers suggest the page's title as the file name.
    const { title } = document
    document.title = isSample ? 'Sample CV' : 'Tailored CV'
    window.addEventListener('afterprint', () => (document.title = title), { once: true })
    window.print()
  }

  function renderPart(part) {
    if (!flaggedIds.has(part.id)) {
      return <span className={part.tailored === part.original ? undefined : 'reworded'}>{part.tailored}</span>
    }
    return (
      <FlaggedPart
        part={part}
        flags={result.flags.filter((flag) => flag.partId === part.id)}
        decision={decisions[part.id]}
        onDecide={(accept) => decide(part.id, accept)}
      />
    )
  }

  return (
    <section className="result" aria-labelledby={id}>
      {printed && <PrintedCv result={result} accepted={accepted} />}
      <div className="result-heading">
        <div>
          <Heading id={id} ref={heading} tabIndex={-1}>
            {title}
          </Heading>
          <p role="status">{progressMessage(flaggedIds.size, left)}</p>
        </div>
        <div>
          <div className="actions">
            {onStartAgain && (
              <button type="button" className="secondary" onClick={onStartAgain}>
                Tailor another CV
              </button>
            )}
            <button type="button" className="secondary" onClick={copy}>
              Copy as plain text
            </button>
            <button type="button" className={isSample ? 'secondary' : undefined} onClick={savePdf}>
              Save as PDF
            </button>
          </div>
          <p className="copied" role="status">
            {message}
          </p>
        </div>
      </div>
      {isSample && (
        <p>
          This is a made-up example, not a real AI result. One change adds a false claim, to show how claims are
          flagged.
        </p>
      )}
      {!result.aiCheckCompleted && !isSample && (
        <p className="warning" role="alert">
          This CV was only partly checked: the AI claim check didn&apos;t run. Read it carefully before you use it.
        </p>
      )}
      <p className="muted">
        {left > 0 && 'Until you accept a change, your CV keeps your original wording. '}
        <span className="reworded">Dotted underlines</span> mark AI&apos;s wording.
      </p>

      <article className="cv" aria-label="CV preview">
        {result.sections.map((section, index) => (
          <section key={index}>
            {section.heading && <h3>{section.heading}</h3>}
            {section.entries.map((entry, i) => (
              <Entry key={i} entry={entry} flaggedIds={flaggedIds} renderPart={renderPart} />
            ))}
          </section>
        ))}
      </article>

      {(result.matched.length > 0 || result.gaps.length > 0) && (
        <section className="panel">
          <h2>How your CV fits the advert</h2>
          <div className="fit">
            <Requirements title="Matched requirements" items={result.matched} />
            <Requirements title="Gaps" items={result.gaps} />
          </div>
        </section>
      )}
    </section>
  )
}

function progressMessage(total, left) {
  if (total === 0) {
    return 'No claims were flagged. Read it through before you use it.'
  }
  if (left === 0) {
    return "You've checked every flagged change. Read it through once more before you use it."
  }
  return `${left} flagged ${left === 1 ? 'change' : 'changes'} left to check`
}

function Entry({ entry, flaggedIds, renderPart }) {
  const titles = [entry.qualification, entry.employer].filter(Boolean)
  const header = [...titles, entry.dates].filter(Boolean)
  // A flagged part needs a line of its own.
  const inline = header.filter((part) => !flaggedIds.has(part.id))
  const flagged = header.filter((part) => flaggedIds.has(part.id))

  return (
    <div className="entry">
      {inline.length > 0 && (
        <div className="entry-heading">
          {inline.map((part) => (
            <div key={part.id} className={part === entry.dates ? 'dates' : 'title'}>
              {renderPart(part)}
            </div>
          ))}
        </div>
      )}
      {flagged.map((part) => (
        <div key={part.id}>{renderPart(part)}</div>
      ))}
      {entry.bullets.length > 0 && (
        // Without a job or course above it, an entry is a block of text rather than a list of points.
        <ul className={header.length > 0 ? undefined : 'block'}>
          {entry.bullets.map((part) => (
            <li key={part.id}>{renderPart(part)}</li>
          ))}
        </ul>
      )}
    </div>
  )
}

// One item for each flagged part, however many flags it has. Once decided it shrinks to the chosen
// wording, so the CV reads as it will be copied.
function FlaggedPart({ part, flags, decision, onDecide }) {
  const id = useId()
  const [open, setOpen] = useState(decision === undefined)
  const button = useRef(null)
  const moveFocus = useRef(false)

  // The button just pressed has been replaced, so focus moves to its replacement.
  useEffect(() => {
    if (moveFocus.current) {
      button.current.focus()
      moveFocus.current = false
    }
  }, [open])

  function toggle(value) {
    moveFocus.current = true
    setOpen(value)
  }

  function choose(accept) {
    onDecide(accept)
    toggle(false)
  }

  if (!open) {
    const text = decision ? part.tailored : part.original
    return (
      <div className="decided">
        {text ? (
          <span id={id} className={decision ? 'reworded' : undefined}>
            {text}
          </span>
        ) : (
          <span id={id} className="left-out">
            Left out: {part.tailored}
          </span>
        )}
        <button ref={button} type="button" className="link" aria-describedby={id} onClick={() => toggle(true)}>
          Change
        </button>
      </div>
    )
  }

  const choices = part.original
    ? [
        ['Keep mine', false],
        ["Use AI's version", true],
      ]
    : [
        ['Leave out', false],
        ['Add it', true],
      ]
  return (
    <div className="flagged">
      <dl>
        <div>
          <dt>Your original</dt>
          <dd>{part.original || 'Nothing in your CV matches, so this is left out.'}</dd>
        </div>
        <div>
          <dt>AI&apos;s version</dt>
          <dd id={id}>
            {markClaims(part.tailored, flags).map((piece, index) =>
              piece.marked ? <mark key={index}>{piece.text}</mark> : piece.text,
            )}
          </dd>
        </div>
        <div className="reasons">
          <dt>Why it&apos;s flagged</dt>
          {flags.map((flag, index) => (
            <dd key={index}>
              “{flag.claim}”: {flag.reason}
            </dd>
          ))}
        </div>
      </dl>
      <div className="choices">
        {choices.map(([label, accept], index) => (
          <button
            key={label}
            ref={index === 0 ? button : undefined}
            type="button"
            className={decision === accept ? undefined : 'secondary'}
            aria-pressed={decision === accept}
            aria-describedby={id}
            onClick={() => choose(accept)}
          >
            {label}
          </button>
        ))}
      </div>
    </div>
  )
}

function Requirements({ title, items }) {
  return (
    <div>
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
    </div>
  )
}
