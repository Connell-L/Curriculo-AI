import { useEffect, useState } from 'react'
import { tailorCv, wakeBackend } from './api.js'
import CvFile from './CvFile.jsx'
import { cvCount, readLimits } from './limits.js'
import Result from './Result.jsx'
import RunDetails from './RunDetails.jsx'
import sample from './sample.json'
import { useFocusOnMount } from './useFocusOnMount.js'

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
  // What the backend says about itself, which can take a minute to arrive if it is asleep.
  const [{ aiMode, limits }, setBackend] = useState({ aiMode: null, limits: readLimits() })

  useEffect(() => {
    wakeBackend().then(setBackend)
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

  // An unknown limit isn't checked here: the backend checks it anyway, and says what is wrong.
  const ready = cv.trim() && advert.trim() && !(cv.length > limits.cvLength) && !(advert.length > limits.advertLength)

  async function submit(event) {
    event.preventDefault()
    setLoading(true)
    setResult(null)
    setError('')
    setRun(null)
    try {
      const reply = await tailorCv(cv, advert, limits.cvsPerDay)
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
                <TextField label="Your CV" value={cv} onChange={setCv} max={limits.cvLength}>
                  <CvFile onText={setCv} maxLength={limits.cvLength} />
                </TextField>
                <TextField label="Job advert" value={advert} onChange={setAdvert} max={limits.advertLength} />
              </div>
              <div className="submit">
                <button type="submit" disabled={!ready}>
                  Tailor my CV
                </button>
                <div className="small-print">
                  <PrivacyNotice aiMode={aiMode} />
                  <p>
                    You can send {limits.cvsPerDay ? `up to ${cvCount(limits.cvsPerDay)}` : 'a limited number of CVs'} a
                    day (days start at midnight UTC), including ones where tailoring fails. Input refused as missing, too
                    long or too large doesn&apos;t count.
                  </p>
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

// `max` is undefined until the backend has said what it is.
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
        {value.length.toLocaleString('en-GB')}
        {max ? ` / ${max.toLocaleString('en-GB')} characters` : value.length === 1 ? ' character' : ' characters'}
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
