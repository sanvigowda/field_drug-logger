import { useEffect, useState } from 'react'

// Step 0 smoke test: ask the backend if it's alive through the Vite proxy.
// The real screens (login, test wizard, history) are built in Step 7.
export default function App() {
  const [health, setHealth] = useState(null)
  const [error, setError] = useState(null)

  useEffect(() => {
    fetch('/api/health')
      .then((res) => {
        if (!res.ok) throw new Error(`HTTP ${res.status}`)
        return res.json()
      })
      .then(setHealth)
      .catch((err) => setError(err.message))
  }, [])

  const status = health ? 'UP' : error ? 'DOWN' : 'checking…'

  return (
    <main className="page">
      <h1>Field Drug Logger</h1>
      <p className="subtitle">Step 0: system check</p>
      <section className="card">
        <div className="row">
          <span className="label">Backend</span>
          <span className={health ? 'up' : error ? 'down' : ''}>{status}</span>
        </div>
        {health && (
          <div className="row">
            <span className="label">Server time</span>
            <span>{new Date(health.serverTime).toLocaleString()}</span>
          </div>
        )}
        {error && (
          <div className="row">
            <span className="label">Error</span>
            <span>{error}</span>
          </div>
        )}
      </section>
    </main>
  )
}
