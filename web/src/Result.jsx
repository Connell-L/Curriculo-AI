import { useEffect, useId, useRef, useState } from 'react'
import { flushSync } from 'react-dom'
import { markClaims } from './markClaims.js'
import { toPlainText } from './plainText.js'
import PrintedCv from './PrintedCv.jsx'
import { useFocusOnMount } from './useFocusOnMount.js'

// Everything from the server goes into the page as React text, never as HTML.
export default function Result({ title, result, onStartAgain, isSample = false }) {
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
  // An older backend doesn't send this.
  const leftOut = result.leftOut ?? []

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

      {leftOut.length > 0 && (
        <section className="panel left-out-lines" aria-labelledby={`${id}-left-out`}>
          <h2 id={`${id}-left-out`}>Left out of this version</h2>
          <p>
            These lines from your CV aren&apos;t used above. Leaving things out is often right, but check that nothing
            you need is missing.
          </p>
          <ul>
            {leftOut.map((line, index) => (
              <li key={index}>{line}</li>
            ))}
          </ul>
        </section>
      )}

      {(result.matched.length > 0 || result.gaps.length > 0) && (
        <section className="panel">
          <h2>How your CV fits the advert</h2>
          <div className="fit">
            <Requirements title="Matched requirements" items={result.matched} />
            {/* The server also lists here a requirement it couldn't confirm, so these mayn't all be missing. */}
            <Requirements
              title="Gaps or not confirmed"
              note="Your CV may still show some of these. We list any we couldn't confirm."
              items={result.gaps}
            />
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
          <dd>{part.original || 'You have no original to keep here, so this is left out.'}</dd>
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

function Requirements({ title, note, items }) {
  return (
    <div>
      <h3>{title}</h3>
      {note && items.length > 0 && <p>{note}</p>}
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
