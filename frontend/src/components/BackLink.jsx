import { Link } from 'react-router'

export default function BackLink({ to = '/', label = 'Home' }) {
  return <Link to={to} className="back">‹ {label}</Link>
}
