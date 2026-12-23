import { useEffect, useState } from 'react'
import { api, fmt, ROLES, type AppUser, type AuthMode, type Role } from '../api'
import { ROLE_LABEL, useAuth } from '../auth'

const ROLE_HELP: Record<Role, string> = {
  VIEWER: 'Dashboard, report previews and downloads',
  OFFICER: 'Viewer + PMS imports and report generation',
  APPROVER: 'Officer + remarks and report approval',
  ADMIN: 'Everything + distribution lists, schedule and users',
}

export default function UsersPage() {
  const { user: me } = useAuth()
  const [users, setUsers] = useState<AppUser[]>([])
  const [message, setMessage] = useState<{ kind: 'ok' | 'bad'; text: string } | null>(null)
  const [form, setForm] = useState({ username: '', displayName: '', role: 'VIEWER' as Role, password: '' })

  const [mode, setMode] = useState<AuthMode>('local')
  useEffect(() => { api.authMode().then(setMode).catch(() => {}) }, [])
  const adMode = mode === 'ad'

  const load = () => api.users().then(setUsers).catch(e => setMessage({ kind: 'bad', text: e.message }))
  useEffect(() => { load() }, [])

  const run = async (action: () => Promise<unknown>, ok: string) => {
    try {
      await action()
      setMessage({ kind: 'ok', text: ok })
      load()
    } catch (e) {
      setMessage({ kind: 'bad', text: (e as Error).message })
    }
  }

  const create = () => run(async () => {
    await api.createUser(form)
    setForm({ username: '', displayName: '', role: 'VIEWER', password: '' })
  }, `User ${form.username} created.`)

  const resetPassword = (u: AppUser) => {
    const password = window.prompt(`New password for ${u.username} (at least 8 characters):`)
    if (password) run(() => api.resetPassword(u.id, password), `Password reset for ${u.username}.`)
  }

  return (
    <div className="stack">
      <section className="panel">
        <div className="panel-head">
          <h2>Add a user</h2>
          <p className="note">{adMode
            ? 'Sign-in uses Active Directory: enter the person\'s company Windows username. Their password stays in AD.'
            : 'Usernames are lower-case. Give the user their password in person and ask them to change it.'}</p>
        </div>
        <div className="panel-body">
          <div className="inline-form">
            <label>Username
              <input value={form.username} autoComplete="off" spellCheck={false}
                onChange={e => setForm({ ...form, username: e.target.value.toLowerCase() })} />
            </label>
            <label>Display name
              <input value={form.displayName} onChange={e => setForm({ ...form, displayName: e.target.value })} placeholder="Name, designation" />
            </label>
            <label>Role
              <select value={form.role} onChange={e => setForm({ ...form, role: e.target.value as Role })}>
                {ROLES.map(r => <option key={r} value={r}>{ROLE_LABEL[r]}</option>)}
              </select>
            </label>
            {!adMode && <label>Initial password
              <input type="password" autoComplete="new-password" value={form.password} onChange={e => setForm({ ...form, password: e.target.value })} />
            </label>}
            <button type="button" className="btn primary" onClick={create}
              disabled={!form.username || !form.displayName || (!adMode && form.password.length < 8)}>Add user</button>
          </div>
          <p className="note small">{ROLE_HELP[form.role]}</p>
          {message && <div className={`banner ${message.kind === 'ok' ? 'banner-ok' : 'banner-bad'}`} role={message.kind === 'bad' ? 'alert' : 'status'}>{message.text}</div>}
        </div>
      </section>

      <section className="panel">
        <div className="panel-head"><h2>Users</h2></div>
        <div className="table-wrap">
          <table>
            <thead><tr><th>Username</th><th>Display name</th><th>Role</th><th>Status</th><th>Last sign-in</th><th><span className="visually-hidden">Actions</span></th></tr></thead>
            <tbody>
              {users.map(u => {
                const self = u.username === me.username
                return (
                  <tr key={u.id}>
                    <td className="mono">{u.username}{self && <span className="pill">You</span>}</td>
                    <td>{u.displayName}</td>
                    <td>
                      <select aria-label={`Role of ${u.username}`} value={u.role} disabled={self}
                        onChange={e => run(() => api.updateUser(u.id, { role: e.target.value as Role }), `${u.username} is now ${ROLE_LABEL[e.target.value as Role]}.`)}>
                        {ROLES.map(r => <option key={r} value={r}>{ROLE_LABEL[r]}</option>)}
                      </select>
                    </td>
                    <td><span className={`pill ${u.active ? 'approved' : 'failed'}`}>{u.active ? 'Active' : 'Disabled'}</span></td>
                    <td className="muted">{fmt.dateTime(u.lastLoginAt)}</td>
                    <td>
                      <span className="cell-actions">
                        {u.localPassword
                          ? <button type="button" className="btn small" onClick={() => resetPassword(u)}>Reset password</button>
                          : <span className="small muted">Password in AD</span>}
                        {!self && <button type="button" className="btn small"
                          onClick={() => run(() => api.updateUser(u.id, { active: !u.active }), `${u.username} ${u.active ? 'disabled' : 'enabled'}.`)}>
                          {u.active ? 'Disable' : 'Enable'}
                        </button>}
                      </span>
                    </td>
                  </tr>
                )
              })}
            </tbody>
          </table>
        </div>
      </section>
    </div>
  )
}
