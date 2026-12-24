const count = (value) => value?.toLocaleString('en-GB') ?? '?'
const seconds = (ms) => `${(ms / 1000).toFixed(1)}s`
const dollars = (value) => `$${Number(value.toFixed(6))}`

// Adds up what is known. A call that didn't report a value makes the total a minimum.
function total(calls, field, format) {
  const known = calls.map((call) => call[field]).filter((value) => value !== null)
  if (known.length === 0) {
    return '?'
  }
  const sum = format(known.reduce((a, b) => a + b))
  return known.length < calls.length ? `at least ${sum}` : sum
}

/** For development: what each AI call in the last run used. The backend only sends this if told to. */
export default function RunDetails({ run }) {
  const { mode, calls } = run
  // Tokens only mean something when a model was called.
  const tokens = (text) => (mode === 'live' || mode === 'record' ? text : 'none')
  return (
    <section className="panel run-details" aria-labelledby="run-details">
      <h2 id="run-details">Run details</h2>
      <p className="muted">Only shown in development. Mode: {mode}</p>
      <div className="table" tabIndex={0} role="group" aria-labelledby="run-details">
        <table>
          <thead>
            <tr>
              <th scope="col">Call</th>
              <th scope="col">Model</th>
              <th scope="col">Input tokens</th>
              <th scope="col">Output tokens</th>
              <th scope="col">Time</th>
              <th scope="col">Cost</th>
            </tr>
          </thead>
          <tbody>
            {calls.map((call, index) => (
              <tr key={index}>
                <th scope="row">
                  {call.prompt}
                  {/* The same call again means that the first one failed. */}
                  {index > 0 && calls[index - 1].prompt === call.prompt && ' (retry)'}
                </th>
                <td>{call.model ?? 'none'}</td>
                <td>{tokens(count(call.inputTokens))}</td>
                <td>{tokens(count(call.outputTokens))}</td>
                <td>{seconds(call.timeMs)}</td>
                <td>{call.costUsd === null ? '?' : dollars(call.costUsd)}</td>
              </tr>
            ))}
          </tbody>
          <tfoot>
            <tr>
              <th scope="row">Total</th>
              <td />
              <td>{tokens(total(calls, 'inputTokens', count))}</td>
              <td>{tokens(total(calls, 'outputTokens', count))}</td>
              <td>{total(calls, 'timeMs', seconds)}</td>
              <td>{total(calls, 'costUsd', dollars)}</td>
            </tr>
          </tfoot>
        </table>
      </div>
    </section>
  )
}
