import { formatDateTime } from '../format.js'
import { timeline } from './logic.js'

/** Old value → new value, for the timeline and the check before saving. */
export function Changes({ changes }) {
  return (
    <ul className="changes">
      {changes.map((c) => (
        <li key={c.field}>
          <span className="muted">{c.label}:</span> <del>{c.from}</del> → <strong>{c.to}</strong>
        </li>
      ))}
    </ul>
  )
}

/** Everything that happened to a test, oldest first. */
export default function Timeline({ entries }) {
  return (
    <section>
      <h2>What happened</h2>
      <ol className="card timeline">
        {timeline(entries).map(({ entry, title, who, changes }) => (
          <li key={entry.recordId}>
            <strong>{title}</strong> <span className="muted">· record #{entry.seq}</span>
            <br />
            <span className="muted">{who} · {formatDateTime(entry.serverTimestamp)}</span>
            {entry.entryType === 'TEST' && <p>Result: <strong>{entry.result}</strong></p>}
            {entry.entryType === 'CORRECTION' && <p>Reason: {entry.amendReason}</p>}
            {changes.length > 0 && <Changes changes={changes} />}
          </li>
        ))}
      </ol>
    </section>
  )
}
