import { useEffect, useState, type FormEvent } from 'react'
import { api, type AuthMode, type Me } from '../api'

/** Product lines and figures as published on sakthiauto.com (home and products pages). */
const PRODUCTS = [
  'Steering knuckles',
  'Brake discs',
  'Brake drums',
  'Caliper brackets & carriers',
  'Front wheel hub units',
  'Differential cases',
  'Engine flywheels',
  'Crankshaft & auxiliary pulleys',
  'Engine bearing caps',
  'Engine & structural brackets',
  'Brake parts & modules',
]

const FIGURES = [
  { value: '40+', label: 'Years foundry heritage' },
  { value: '70M+', label: 'Vehicles on road' },
  { value: '>90%', label: 'Indian PV knuckle share' },
]

export default function LoginPage({ onLogin }: { onLogin: (me: Me) => void }) {
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)
  const [mode, setMode] = useState<AuthMode>('local')

  useEffect(() => {
    api.csrf().catch(() => {})
    api.authMode().then(setMode).catch(() => {})
  }, [])

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      onLogin(await api.login(username.trim(), password))
    } catch (err) {
      setError((err as Error).message)
      setPassword('')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="login">
      <section className="login-brand" aria-label="About Sakthi Auto Components">
        <div className="login-glass">
          <img className="login-logo" src="/sakthi-logo.png" alt="Sakthi Auto" width={146} height={69} />
          <p className="login-kicker">Sakthi Auto Components Limited</p>
          <h1 className="login-headline">Tier-1 global automotive foundry &amp; machining</h1>
          <p className="login-lead">
            Safety-critical ductile iron (SG) and grey iron components, cast and machined for leading automotive OEMs.
          </p>

          <dl className="login-figures">
            {FIGURES.map(f => (
              <div key={f.label}>
                <dt>{f.label}</dt>
                <dd>{f.value}</dd>
              </div>
            ))}
          </dl>

          <h2 className="login-subhead">What we manufacture</h2>
          <ul className="login-products">
            {PRODUCTS.map(p => <li key={p}>{p}</li>)}
          </ul>

          <p className="login-cert">IATF 16949 · ISO 14001 · ISO 45001 · TISAX AL2 · ISO/IEC 27001</p>
        </div>
      </section>

      <section className="login-panel">
        <form className="login-form" onSubmit={submit} noValidate>
          <img className="login-logo-sm" src="/sakthi-logo.png" alt="" width={110} height={52} />
          <div>
            <h2>Sign in</h2>
            <p className="note">Manufacturing MIS: Foundry, Machine Shop and Rejection reports</p>
          </div>

          {mode === 'ad' && <p className="note small">Use your company Windows username and password.</p>}
          <label className="block">Username
            <input name="username" autoComplete="username" autoCapitalize="none" spellCheck={false} required autoFocus
              value={username} onChange={e => setUsername(e.target.value)} />
          </label>
          <label className="block">Password
            <input name="password" type="password" autoComplete="current-password" required
              value={password} onChange={e => setPassword(e.target.value)} />
          </label>

          {error && <div className="banner banner-bad" role="alert">{error}</div>}

          <button type="submit" className="btn primary login-submit" disabled={busy || !username.trim() || !password}>
            {busy ? 'Signing in…' : 'Sign in'}
          </button>
          <p className="note small">Access is role-based. Ask the MIS administrator for an account or a password reset.</p>
        </form>
        <p className="login-foot small muted">© Sakthi Auto Components Limited · Internal use only</p>
      </section>
    </div>
  )
}
