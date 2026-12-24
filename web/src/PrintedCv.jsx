import { createPortal } from 'react-dom'
import { finalCv } from './finalCv.js'

/** The CV on its own, for printing or saving as a PDF. It is hidden on screen, and hides the page in print. */
export default function PrintedCv({ result, accepted }) {
  return createPortal(
    <article className="printed">
      {finalCv(result, accepted).map((section, index) => (
        <section key={index}>
          {section.heading && <h2>{section.heading}</h2>}
          {section.entries.map(({ titles, dates, bullets }, i) => {
            const hasHeader = titles.length + dates.length > 0
            return (
              <div key={i} className="entry">
                {hasHeader && (
                  <div className="entry-heading">
                    {titles.map((title, n) => (
                      <div key={n} className="title">
                        {title}
                      </div>
                    ))}
                    {dates.map((date, n) => (
                      <div key={n} className="dates">
                        {date}
                      </div>
                    ))}
                  </div>
                )}
                {bullets.length > 0 && (
                  <ul className={hasHeader ? undefined : 'block'}>
                    {bullets.map((bullet, n) => (
                      <li key={n}>{bullet}</li>
                    ))}
                  </ul>
                )}
              </div>
            )
          })}
        </section>
      ))}
    </article>,
    document.body,
  )
}
