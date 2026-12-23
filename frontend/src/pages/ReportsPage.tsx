import { useCallback, useEffect, useState } from 'react'
import { api, fmt, REPORT_LABEL, type Department, type Product, type ReportRun, type ReportTypeInfo } from '../api'
import { useAuth } from '../auth'

/** Backend enums (DRAFT, EMAILED, SCHEDULED) shown in sentence case. */
const cap = (s: string) => (s ? s.charAt(0) + s.slice(1).toLowerCase() : s)

export default function ReportsPage() {
  const [types, setTypes] = useState<ReportTypeInfo[]>([])
  const [runs, setRuns] = useState<ReportRun[]>([])
  const [departments, setDepartments] = useState<Department[]>([])
  const [products, setProducts] = useState<Product[]>([])
  const [selected, setSelected] = useState<ReportRun | null>(null)
  const [message, setMessage] = useState<{ kind: 'ok' | 'bad'; text: string } | null>(null)
  const [busy, setBusy] = useState(false)
  const { can } = useAuth()

  const loadRuns = useCallback(() => api.runs().then(setRuns).catch(e => setMessage({ kind: 'bad', text: e.message })), [])

  useEffect(() => {
    api.reportTypes().then(setTypes).catch(e => setMessage({ kind: 'bad', text: e.message }))
    api.departments().then(setDepartments).catch(() => {})
    api.products().then(setProducts).catch(() => {})
    loadRuns()
  }, [loadRuns])

  const runSchedule = async (job: 'weekly' | 'monthly') => {
    setBusy(true)
    try {
      const out = await api.runSchedule(job)
      setMessage({ kind: 'ok', text: `Scheduled ${job} job ran now: ${out.length} report(s) generated${out.some(r => r.emailed) ? ' and emailed' : ''}.` })
      loadRuns()
    } catch (e) {
      setMessage({ kind: 'bad', text: (e as Error).message })
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="stack">
      {can('OFFICER') && <section className="panel">
        <div className="panel-head"><h2>Generate a report</h2></div>
        <div className="ruled-cols">
          {types.map(t => (
            <GenerateForm key={t.type} info={t} departments={departments} products={products}
              onDone={(run, err) => {
                if (err) setMessage({ kind: 'bad', text: err })
                else if (run) {
                  setMessage(run.status === 'FAILED'
                    ? { kind: 'bad', text: `Generation failed: ${run.message}` }
                    : { kind: 'ok', text: `${REPORT_LABEL[run.reportType]} report generated as draft. Review and approve it below.` })
                  loadRuns()
                  if (run.status !== 'FAILED') setSelected(run)
                }
              }} />
          ))}
        </div>
      </section>}

      {message && <div className={`banner ${message.kind === 'ok' ? 'banner-ok' : 'banner-bad'}`} role={message.kind === 'bad' ? 'alert' : 'status'}>{message.text}</div>}

      {selected && <ReviewPanel run={selected} onClose={() => setSelected(null)}
        onSaved={r => { setSelected(r); loadRuns(); setMessage({ kind: 'ok', text: r.status === 'APPROVED' ? 'Report approved. The PDF now carries the sign-off.' : 'Remarks saved.' }) }} />}

      <section className="panel">
        <div className="panel-head"><h2>Report archive</h2></div>
        <div className="table-wrap">
          <table>
            <thead><tr><th>Report</th><th>Period</th><th>Filters</th><th>Status</th><th>Trigger</th><th>Generated</th><th>Files</th><th><span className="visually-hidden">Actions</span></th></tr></thead>
            <tbody>
              {runs.map(r => (
                <tr key={r.id} className={selected?.id === r.id ? 'is-selected' : undefined}>
                  <td>{REPORT_LABEL[r.reportType]}</td>
                  <td className="nowrap">{fmt.date(r.periodFrom)} to {fmt.date(r.periodTo)}</td>
                  <td className="muted">{[r.departmentCode, r.partNo].filter(Boolean).join(', ') || 'All'}</td>
                  <td><span className={`pill ${r.status.toLowerCase()}`}>{cap(r.status)}</span>{r.emailed && <span className="pill">Emailed</span>}</td>
                  <td className="muted">{cap(r.triggerType)}</td>
                  <td>{fmt.dateTime(r.generatedAt)}</td>
                  <td>
                    {r.status !== 'FAILED' && <span className="cell-actions">
                      <a href={api.downloadUrl(r.id, 'pdf')}>PDF</a><a href={api.downloadUrl(r.id, 'excel')}>Excel</a>
                    </span>}
                  </td>
                  <td>{r.status !== 'FAILED' && <button type="button" className="btn small" onClick={() => setSelected(r)}>Review</button>}</td>
                </tr>
              ))}
              {!runs.length && <tr><td colSpan={8} className="empty-row">No reports yet.{can('OFFICER') && ' Generate one above.'}</td></tr>}
            </tbody>
          </table>
        </div>
      </section>

      <section className="panel">
        <div className="panel-head">
          <h2>Automatic schedule</h2>
          {can('ADMIN') && <div className="actions">
            <button type="button" className="btn" disabled={busy} onClick={() => runSchedule('weekly')}>Run weekly job now</button>
            <button type="button" className="btn" disabled={busy} onClick={() => runSchedule('monthly')}>Run monthly job now</button>
          </div>}
        </div>
        <div className="panel-body">
          <p className="note">Weekly reports run every Monday 09:00 for the previous Monday to Sunday; the monthly rejection report runs on the 2nd at 09:00.
            Each run is archived above and emailed to its distribution list when mail is enabled.</p>
        </div>
      </section>
    </div>
  )
}

function GenerateForm({ info, departments, products, onDone }: {
  info: ReportTypeInfo; departments: Department[]; products: Product[]
  onDone: (run: ReportRun | null, error?: string) => void
}) {
  const [from, setFrom] = useState(info.defaultFrom)
  const [to, setTo] = useState(info.defaultTo)
  const [dept, setDept] = useState('')
  const [part, setPart] = useState('')
  const [busy, setBusy] = useState(false)
  const monthly = info.type === 'MONTHLY_REJECTION'

  const generate = async () => {
    setBusy(true)
    try {
      onDone(await api.generate(info.type, from, to, dept || undefined, part || undefined))
    } catch (e) {
      onDone(null, (e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="generate">
      <div>
        <h3>{info.title}</h3>
        <p className="note">Pre-filled with {monthly ? 'last full month' : 'last full week (Monday to Sunday)'}.</p>
      </div>
      <div className="form-row">
        <label>From<input type="date" value={from} onChange={e => setFrom(e.target.value)} /></label>
        <label>To<input type="date" value={to} onChange={e => setTo(e.target.value)} /></label>
      </div>
      <div className="form-row">
        {monthly && (
          <label>Department
            <select value={dept} onChange={e => setDept(e.target.value)}>
              <option value="">All</option>
              {departments.map(d => <option key={d.code} value={d.code}>{d.name}</option>)}
            </select>
          </label>
        )}
        <label>Part
          <select value={part} onChange={e => setPart(e.target.value)}>
            <option value="">All</option>
            {products.map(p => <option key={p.partNo} value={p.partNo}>{p.partNo}</option>)}
          </select>
        </label>
      </div>
      <button type="button" className="btn primary" disabled={busy} onClick={generate}>{busy ? 'Generating…' : 'Generate PDF + Excel'}</button>
    </div>
  )
}

function ReviewPanel({ run, onClose, onSaved }: { run: ReportRun; onClose: () => void; onSaved: (r: ReportRun) => void }) {
  const { user, can } = useAuth()
  const [remarks, setRemarks] = useState(run.remarks ?? '')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const editable = can('APPROVER') && run.status === 'DRAFT'

  useEffect(() => { setRemarks(run.remarks ?? '') }, [run])

  const save = async (approve: boolean) => {
    setBusy(true)
    try {
      onSaved(await api.signOff(run.id, remarks, approve))
      setError(null)
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <section className="panel is-selected" aria-label="Report review">
      <div className="panel-head">
        <div>
          <h2>Review: {REPORT_LABEL[run.reportType]} <span className={`pill ${run.status.toLowerCase()}`}>{cap(run.status)}</span></h2>
          <p className="note">{fmt.date(run.periodFrom)} to {fmt.date(run.periodTo)} · generated by {run.generatedBy}
            {run.approvedBy && <> · approved by {run.approvedBy}, {fmt.dateTime(run.approvedAt)}</>}</p>
        </div>
        <button type="button" className="btn small" onClick={onClose}>Close</button>
      </div>
      <div className="panel-body">
        <h3 className="summary-head">Auto-generated summary</h3>
        <ul className="summary">{(run.summary ?? '').split('\n').filter(Boolean).map((s, i) => <li key={i}>{s}</li>)}</ul>
        {editable ? (
          <>
            <label className="block">Remarks / corrective actions
              <textarea rows={4} value={remarks} onChange={e => setRemarks(e.target.value)}
                placeholder="e.g. Blowholes on CB-1107: degassing practice reviewed with melting in-charge; trial on 25-Nov." />
            </label>
            <p className="note small">Approving signs this report as <b>{user.displayName}</b>. An approved report can no longer be edited.</p>
          </>
        ) : (
          <>
            {run.remarks && <><h3 className="summary-head">Remarks</h3><p>{run.remarks}</p></>}
            {run.status === 'DRAFT' && <p className="note small">Approval needs the Approver role.</p>}
          </>
        )}
        {error && <div className="banner banner-bad" role="alert">{error}</div>}
        <div className="actions">
          {editable && <button type="button" className="btn primary" disabled={busy} onClick={() => save(true)}>Approve report</button>}
          {editable && <button type="button" className="btn" disabled={busy} onClick={() => save(false)}>Save remarks</button>}
          <a className="btn" href={api.downloadUrl(run.id, 'pdf')}>Download PDF</a>
          <a className="btn" href={api.downloadUrl(run.id, 'excel')}>Download Excel</a>
        </div>
      </div>
    </section>
  )
}
