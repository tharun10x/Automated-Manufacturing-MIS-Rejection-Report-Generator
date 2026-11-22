import { useEffect, useState } from 'react'
import { api, REPORT_LABEL, type Recipient, type ReportTypeKey } from '../api'

const TYPES = Object.keys(REPORT_LABEL) as ReportTypeKey[]

export default function SettingsPage() {
  const [recipients, setRecipients] = useState<Recipient[]>([])
  const [type, setType] = useState<ReportTypeKey>('WEEKLY_FOUNDRY')
  const [email, setEmail] = useState('')
  const [error, setError] = useState<string | null>(null)

  const load = () => api.recipients().then(setRecipients).catch(e => setError(e.message))
  useEffect(() => { load() }, [])

  const add = async () => {
    try {
      await api.addRecipient(type, email)
      setEmail(''); setError(null); load()
    } catch (e) {
      setError((e as Error).message)
    }
  }

  return (
    <div className="stack">
      <section className="card">
        <h3>Distribution lists</h3>
        <p className="muted small">Scheduled reports are emailed (PDF + Excel attached) to these addresses. Mail is sent only when
          <code> mis.mail.enabled=true</code> in the backend configuration.</p>
        <div className="upload-row">
          <select value={type} onChange={e => setType(e.target.value as ReportTypeKey)}>
            {TYPES.map(t => <option key={t} value={t}>{REPORT_LABEL[t]}</option>)}
          </select>
          <input type="email" placeholder="name@company.com" value={email} onChange={e => setEmail(e.target.value)} />
          <button className="btn primary" disabled={!email} onClick={add}>Add</button>
        </div>
        {error && <div className="banner banner-bad">{error}</div>}
      </section>

      <section className="grid-3">
        {TYPES.map(t => (
          <div key={t} className="card">
            <h3>{REPORT_LABEL[t]}</h3>
            <ul className="recipients">
              {recipients.filter(r => r.reportType === t).map(r => (
                <li key={r.id}>{r.email}
                  <button className="link" onClick={() => api.removeRecipient(r.id).then(load)}>remove</button>
                </li>
              ))}
              {!recipients.some(r => r.reportType === t) && <li className="muted">No recipients yet.</li>}
            </ul>
          </div>
        ))}
      </section>
    </div>
  )
}
