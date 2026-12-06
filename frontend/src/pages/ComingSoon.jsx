import BackLink from '../components/BackLink.jsx'

/** Stand-in for screens built in the later pieces of Step 7. */
export default function ComingSoon({ title, piece }) {
  return (
    <main className="page">
      <BackLink />
      <h1>{title}</h1>
      <p className="muted">Coming in Step 7, piece {piece}.</p>
    </main>
  )
}
