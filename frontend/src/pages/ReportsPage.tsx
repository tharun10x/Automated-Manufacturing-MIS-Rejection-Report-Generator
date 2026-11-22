import { useCallback, useEffect, useState } from 'react'
import { api, fmt, REPORT_LABEL, type Department, type Product, type ReportRun, type ReportTypeInfo } from '../api'

export default function ReportsPage() {
  const [types, setTypes] = useState<ReportTypeInfo[]>([])
  const [runs, setRuns] = useState<ReportRun[]>([])
  const [departments, setDepartments] = useState<Department[]>([])
  const [products, setProducts] = useState<Product[]>([])
  const [selected, setSelected] = useState<ReportRun | null>(null)
  const [message, setMessage] = useState<{ kind: 'ok' | 'bad'; text: string } | null>(null)
  const [busy, setBusy] = useState(false)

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
      <section className="grid-3">
        {types.map(t => (
          <GenerateCard key={t.type} info={t} departments={departments} products={products}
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
      </section>

      <section className="card row-between">
        <div>
          <h3>Automatic schedule</h3>
          <p className="muted small">Weekly reports run every Monday 09:00 for the previous Mon–Sun; the monthly rejection report runs on the 2nd at 09:00.
            Each run is archived below and emailed to its distribution list when mail is enabled.</p>
        </div>
        <div className="actions">
          <button className="btn ghost" disabled={busy} onClick={() => runSchedule('weekly')}>Run weekly job now</button>
          <button className="btn ghost" disabled={busy} onClick={() => runSchedule('monthly')}>Run monthly job now</button>
        </div>
      </section>

      {message && <div className={`banner ${message.kind === 'ok' ? 'banner-ok' : 'banner-bad'}`}>{message.text}</div>}

      {selected && <ReviewPanel run={selected} onClose={() => setSelected(null)}
        onSaved={r => { setSelected(r); loadRuns(); setMessage({ kind: 'ok', text: r.status === 'APPROVED' ? 'Report approved. The PDF now carries the sign-off.' : 'Remarks saved.' }) }} />}

      <section className="card">
        <h3>Report archive</h3>
        <div className="table-wrap">
          <table>
            <thead><tr><th>Report</th><th>Period</th><th>Filters</th><th>Status</th><th>Trigger</th><th>Generated</th><th>Files</th><th></th></tr></thead>
            <tbody>
              {runs.map(r => (
                <tr key={r.id}>
                  <td>{REPORT_LABEL[r.reportType]}</td>
                  <td>{fmt.date(r.periodFrom)} – {fmt.date(r.periodTo)}</td>
                  <td className="muted">{[r.departmentCode, r.partNo].filter(Boolean).join(' · ') || '—'}</td>
                  <td><span className={`pill ${r.status.toLowerCase()}`}>{r.status}</span>{r.emailed && <span className="pill">EMAILED</span>}</td>
                  <td className="muted">{r.triggerType}</td>
                  <td>{fmt.dateTime(r.generatedAt)}</td>
                  <td>
                    {r.status !== 'FAILED' && <>
                      <a href={api.downloadUrl(r.id, 'pdf')}>PDF</a> · <a href={api.downloadUrl(r.id, 'excel')}>Excel</a>
                    </>}
                  </td>
                  <td>{r.status !== 'FAILED' && <button className="btn small" onClick={() => setSelected(r)}>Review</button>}</td>
                </tr>
              ))}
              {!runs.length && <tr><td colSpan={8} className="muted">No reports yet. Generate one above.</td></tr>}
            </tbody>
          </table>
        </div>
      </section>
    </div>
  )
}

function GenerateCard({ info, departments, products, onDone }: {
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
    <div className="card generate">
      <h3>{info.title}</h3>
      <p className="muted small">Pre-filled with {monthly ? 'last full month' : 'last full week (Mon–Sun)'}.</p>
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
      <button className="btn primary" disabled={busy} onClick={generate}>{busy ? 'Generating…' : 'Generate PDF + Excel'}</button>
    </div>
  )
}

function ReviewPanel({ run, onClose, onSaved }: { run: ReportRun; onClose: () => void; onSaved: (r: ReportRun) => void }) {
  const [remarks, setRemarks] = useState(run.remarks ?? '')
  const [approver, setApprover] = useState(run.approvedBy ?? '')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => { setRemarks(run.remarks ?? ''); setApprover(run.approvedBy ?? '') }, [run])

  const save = async (approve: boolean) => {
    if (approve && !approver.trim()) { setError('Enter the approver name to approve.'); return }
    setBusy(true)
    try {
      onSaved(await api.signOff(run.id, remarks, approve ? approver.trim() : undefined))
      setError(null)
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <section className="card review">
      <div className="row-between">
        <h3>Review · {REPORT_LABEL[run.reportType]} · {fmt.date(run.periodFrom)} – {fmt.date(run.periodTo)}
          {' '}<span className={`pill ${run.status.toLowerCase()}`}>{run.status}</span></h3>
        <button className="btn ghost small" onClick={onClose}>Close</button>
      </div>
      <h4>Auto-generated summary</h4>
      <ul className="summary">{(run.summary ?? '').split('\n').filter(Boolean).map((s, i) => <li key={i}>{s}</li>)}</ul>
      <label className="block">Remarks / corrective actions
        <textarea rows={4} value={remarks} onChange={e => setRemarks(e.target.value)}
          placeholder="e.g. Blowholes on CB-1107: degassing practice reviewed with melting in-charge; trial on 25-Nov." />
      </label>
      <div className="form-row">
        <label>Approved by<input value={approver} onChange={e => setApprover(e.target.value)} placeholder="Name, designation" /></label>
      </div>
      {error && <div className="banner banner-bad">{error}</div>}
      <div className="actions">
        <button className="btn ghost" disabled={busy} onClick={() => save(false)}>Save remarks</button>
        <button className="btn primary" disabled={busy} onClick={() => save(true)}>Approve report</button>
        <a className="btn ghost" href={api.downloadUrl(run.id, 'pdf')}>Download PDF</a>
        <a className="btn ghost" href={api.downloadUrl(run.id, 'excel')}>Download Excel</a>
      </div>
    </section>
  )
}
