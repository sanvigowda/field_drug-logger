// Accounts: list, create, edit, switch off, set a new password.
// Accounts are never deleted, because old records point to them.

import { useEffect, useState } from 'react'

import { api } from '../api.js'
import BackLink from '../components/BackLink.jsx'
import { formatDateTime, ROLE_LABELS } from '../format.js'
import { useAuth } from '../hooks.js'
import { Field } from '../newtest/FormSteps.jsx'
import { checkUser, ROLES, userChanges } from './logic.js'

const EMPTY = { username: '', fullName: '', badgeNo: '', role: 'OPERATOR', password: '' }

function UserForm({ account, isMe, onDone, onCancel }) {
  const [form, setForm] = useState(account ? { ...EMPTY, ...account, badgeNo: account.badgeNo ?? '' } : EMPTY)
  const [errors, setErrors] = useState({})
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)
  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value })

  async function save(json, message) {
    setBusy(true)
    setError(null)
    try {
      const saved = await api(account ? `/api/users/${account.id}` : '/api/users',
        { method: account ? 'PATCH' : 'POST', json })
      onDone(saved, message(saved))
    } catch (e) {
      setError(e.message)
      setBusy(false)
    }
  }

  function submit(e) {
    e.preventDefault()
    const found = checkUser(form, !account)
    setErrors(found)
    if (Object.keys(found).length) return
    if (!account) {
      save({
        username: form.username.trim(),
        fullName: form.fullName.trim(),
        badgeNo: form.badgeNo.trim() || null,
        role: form.role,
        password: form.password,
      }, (u) => `Account ${u.username} created. Ask them to change the password after the first login.`)
      return
    }
    const changes = userChanges(account, form)
    if (Object.keys(changes).length === 0) setError('Nothing has been changed.')
    else save(changes, (u) => `${u.fullName} saved.`)
  }

  function toggle() {
    if (account.enabled && !window.confirm(`Switch off ${account.fullName}'s account? They can't log in or send tests until you switch it on again. Their records stay.`)) return
    save({ enabled: !account.enabled }, (u) => `${u.fullName}'s account is ${u.enabled ? 'on' : 'off'}.`)
  }

  return (
    <form className="card stack" onSubmit={submit} noValidate>
      <h2 className="form-title">{account ? account.username : 'New account'}</h2>
      {!account && (
        <Field label="Username" error={errors.username}>
          <input value={form.username} onChange={set('username')} autoCapitalize="none" spellCheck="false" autoComplete="off" />
        </Field>
      )}
      <Field label="Full name" error={errors.fullName}>
        <input value={form.fullName} onChange={set('fullName')} maxLength={200} autoComplete="off" />
      </Field>
      <Field label="Badge number (optional)">
        <input value={form.badgeNo} onChange={set('badgeNo')} maxLength={50} autoComplete="off" />
      </Field>
      <Field label="Role">
        <select value={form.role} onChange={set('role')} disabled={isMe}>
          {ROLES.map((r) => <option key={r} value={r}>{ROLE_LABELS[r]}</option>)}
        </select>
      </Field>
      {!isMe && (
        <Field label={account ? 'New password (leave empty to keep)' : 'First password'} error={errors.password}>
          <input type="password" value={form.password} onChange={set('password')} autoComplete="new-password" />
        </Field>
      )}
      {isMe && (
        <p className="muted">
          This is you. Only another admin can change your role or switch you off. Your password is under My account.
        </p>
      )}
      {error && <p className="error" role="alert">{error}</p>}
      <div className="actions">
        <button type="button" className="button" onClick={onCancel} disabled={busy}>Cancel</button>
        <button type="submit" className="button button-primary" disabled={busy}>
          {busy ? 'Saving…' : account ? 'Save' : 'Create'}
        </button>
      </div>
      {account && !isMe && (
        <button type="button" className={account.enabled ? 'link-button danger' : 'link-button'} onClick={toggle} disabled={busy}>
          {account.enabled ? 'Switch this account off' : 'Switch this account on'}
        </button>
      )}
    </form>
  )
}

export default function Users() {
  const { user: me } = useAuth()
  const [users, setUsers] = useState(null)
  const [open, setOpen] = useState(null) // a user's id, or 'new'
  const [message, setMessage] = useState(null)
  const [error, setError] = useState(null)

  useEffect(() => {
    let cancelled = false
    api('/api/users')
      .then((list) => !cancelled && setUsers(list))
      .catch((e) => !cancelled && setError(e.message))
    return () => {
      cancelled = true
    }
  }, [])

  function show(id) {
    setMessage(null)
    setOpen(id)
  }

  function done(saved, text) {
    setUsers((list) => (list.some((u) => u.id === saved.id)
      ? list.map((u) => (u.id === saved.id ? saved : u)) : [...list, saved]))
    setOpen(null)
    window.scrollTo(0, 0) // the message is at the top
    setMessage(text)
  }

  return (
    <main className="page stack">
      <BackLink />
      <h1>Users</h1>
      {message && <p className="success" role="status">{message}</p>}
      {error && <p className="error" role="alert">{error}</p>}
      {!users && !error && <p className="muted">Loading…</p>}
      {users && (open === 'new'
        ? <UserForm onDone={done} onCancel={() => setOpen(null)} />
        : <button type="button" className="button button-primary" onClick={() => show('new')}>Add a user</button>)}
      <ul className="test-list">
        {users?.map((u) => (
          <li key={u.id}>
            {open === u.id
              ? <UserForm account={u} isMe={u.id === me.id} onDone={done} onCancel={() => setOpen(null)} />
              : (
                <button type="button" className={u.enabled ? 'choice' : 'choice off'} onClick={() => show(u.id)}>
                  <span className="row-between">
                    <strong>{u.fullName}</strong>
                    <span className={u.enabled ? 'pill pill-ok' : 'pill pill-warn'}>{u.enabled ? ROLE_LABELS[u.role] : 'Off'}</span>
                  </span>
                  <span className="choice-text">{u.username}{u.badgeNo && ` · badge ${u.badgeNo}`}</span>
                  <span className="choice-meta">Since {formatDateTime(u.createdAt)}</span>
                </button>
              )}
          </li>
        ))}
      </ul>
    </main>
  )
}
