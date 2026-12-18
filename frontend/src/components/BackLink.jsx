import { Link } from 'react-router'

export default function BackLink({ to = '/', label = 'Home', state }) {
  return <Link to={to} state={state} className="back">‹ {label}</Link>
}
