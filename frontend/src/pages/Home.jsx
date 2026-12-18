import { Link } from 'react-router'

import { useAuth } from '../hooks.js'

// The home screen: one big button per thing this person can do.
const TILES = [
  { to: '/tests/new', title: 'New test', text: 'Run a kit, photograph it, get a result', primary: true },
  { to: '/history', title: 'History', text: 'Find tests, see corrections' },
  { to: '/outbox', title: 'Saved on this phone', text: 'Tests waiting for a connection' },
  { to: '/verify', title: 'Verify records', text: 'Check nothing has been changed', roles: ['SUPERVISOR', 'ADMIN'] },
  { to: '/admin/users', title: 'Users', text: 'Accounts and roles', roles: ['ADMIN'] },
  { to: '/admin/profiles', title: 'Test kits', text: 'Kit profiles and versions', roles: ['ADMIN'] },
  { to: '/account', title: 'My account', text: 'Change your password' },
]

export default function Home() {
  const { hasRole } = useAuth()
  const tiles = TILES.filter((t) => !t.roles || hasRole(...t.roles))
  return (
    <main className="page">
      <nav className="tiles">
        {tiles.map((t) => (
          <Link key={t.to} to={t.to} className={t.primary ? 'tile tile-primary' : 'tile'}>
            <span className="tile-title">{t.title}</span>
            <span className="tile-text">{t.text}</span>
          </Link>
        ))}
      </nav>
    </main>
  )
}
