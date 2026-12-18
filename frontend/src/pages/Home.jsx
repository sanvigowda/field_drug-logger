import { Link } from 'react-router'

import Icon from '../components/Icon.jsx'
import { useAuth } from '../hooks.js'

// The home screen: one tile per thing this person can do.
const TILES = [
  { to: '/tests/new', icon: 'flask', title: 'New test', text: 'Run a kit, photograph it, get a result', primary: true },
  { to: '/history', icon: 'history', title: 'History', text: 'Find tests, see corrections' },
  { to: '/outbox', icon: 'phone', title: 'Saved on this phone', text: 'Tests waiting for a connection' },
  { to: '/verify', icon: 'shield', title: 'Verify records', text: 'Check nothing has been changed', roles: ['SUPERVISOR', 'ADMIN'] },
  { to: '/admin/users', icon: 'users', title: 'Users', text: 'Accounts and roles', roles: ['ADMIN'] },
  { to: '/admin/profiles', icon: 'kit', title: 'Test kits', text: 'Kit profiles and versions', roles: ['ADMIN'] },
  { to: '/account', icon: 'user', title: 'My account', text: 'Change your password' },
]

export default function Home() {
  const { hasRole } = useAuth()
  const tiles = TILES.filter((t) => !t.roles || hasRole(...t.roles))
  return (
    <main className="page">
      <nav className="tiles">
        {tiles.map((t) => (
          <Link key={t.to} to={t.to} className={t.primary ? 'tile tile-primary' : 'tile'}>
            <span className="tile-icon"><Icon name={t.icon} /></span>
            <span className="tile-title">{t.title}</span>
            <span className="tile-text">{t.text}</span>
          </Link>
        ))}
      </nav>
    </main>
  )
}
