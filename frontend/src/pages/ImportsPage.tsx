import { useCallback, useEffect, useState } from 'react'
import { api, fmt, type ImportError, type ImportLog } from '../api'
import { useAuth } from '../auth'

type Kind = 'production' | 'inspection'

const HELP: Record<Kind, string> = {
  production: 'Shift-wise production from PMS: date, shift, dept_code, part_no, machine_code, work_order, planned_qty, produced_qty, poured_weight_kg',
  inspection: 'Inspection results from PMS: date, shift, dept_code, part_no, stage, work_order, inspected/accepted/rejected/reworked qty, defect_code',
}

/** Backend enums (PRODUCTION, SUCCESS, PARTIAL) shown in sentence case. */
const cap = (s: string) => (s ? s.charAt(0) + s.slice(1).toLowerCase() : s)

export default function ImportsPage({ onImported }: { onImported: () => void }) {
  const [history, setHistory] = useState<ImportLog[]>([])
  const [errorsFor, setErrorsFor] = useState<ImportLog | null>(null)
  const [errors, setErrors] = useState<ImportError[]>([])
  const { can } = useAuth()

  const load = useCallback(() => { api.imports().then(setHistory).catch(() => {}) }, [])
  useEffect(load, [load])

  const showErrors = (log: ImportLog) => {
    setErrorsFor(log)
    api.importErrors(log.id).then(setErrors).catch(() => setErrors([]))
  }

  return (
    <div className="stack">
      {can('OFFICER') ? (
        <section className="panel">
          <div className="panel-head"><h2>Upload a PMS file</h2></div>
          <div className="ruled-cols">
            {(['production', 'inspection'] as Kind[]).map(k => (
              <UploadForm key={k} kind={k} onDone={log => { load(); onImported(); if (log.errorRows) showErrors(log) }} />
            ))}
          </div>
        </section>
      ) : (
        <div className="banner banner-warn" role="status">Your role can view import history. Uploading PMS files needs the Officer role.</div>
      )}

      {errorsFor && (
        <section className="panel is-selected" aria-label="Rejected rows">
          <div className="panel-head">
            <div>
              <h2>Rejected rows in import #{errorsFor.id}</h2>
              <p className="note">{errorsFor.fileName}</p>
            </div>
            <div className="actions">
              <a className="btn small" href={`/api/imports/${errorsFor.id}/errors.csv`}>Download as CSV</a>
              <button type="button" className="btn small" onClick={() => setErrorsFor(null)}>Close</button>
            </div>
            <p className="note">Fix these rows in PMS or in the file and upload again. Rows already loaded are skipped automatically, so re-uploading the whole file is safe.</p>
          </div>
          <div className="table-wrap">
            <table>
              <thead><tr><th className="num">Line</th><th>Problem</th><th>Original row</th></tr></thead>
              <tbody>
                {errors.slice(0, 200).map(e => <tr key={e.id}><td className="num">{e.lineNo}</td><td>{e.message}</td><td className="mono small">{e.rawLine}</td></tr>)}
              </tbody>
            </table>
          </div>
          {errors.length > 200 && <div className="panel-body"><p className="note">Showing first 200 of {errors.length}. Download the CSV for all.</p></div>}
        </section>
      )}

      <section className="panel">
        <div className="panel-head"><h2>Import history</h2></div>
        <div className="table-wrap">
          <table>
            <thead><tr><th className="num">#</th><th>Type</th><th>File</th><th>Source</th><th>When</th><th className="num">Rows</th><th className="num">Loaded</th><th className="num">Duplicates</th><th className="num">Errors</th><th>Status</th></tr></thead>
            <tbody>
              {history.map(h => (
                <tr key={h.id} className={errorsFor?.id === h.id ? 'is-selected' : undefined}>
                  <td className="num">{h.id}</td><td>{cap(h.importType)}</td><td>{h.fileName}</td><td className="muted">{h.source}</td><td className="nowrap">{fmt.dateTime(h.startedAt)}</td>
                  <td className="num">{fmt.int(h.totalRows)}</td><td className="num">{fmt.int(h.loadedRows)}</td><td className="num">{fmt.int(h.duplicateRows)}</td>
                  <td className="num">{h.errorRows ? <button type="button" className="link" onClick={() => showErrors(h)}>{fmt.int(h.errorRows)}</button> : 0}</td>
                  <td><span className={`pill ${h.status.toLowerCase()}`}>{cap(h.status)}</span></td>
                </tr>
              ))}
              {!history.length && <tr><td colSpan={10} className="empty-row">Nothing imported yet.</td></tr>}
            </tbody>
          </table>
        </div>
      </section>
    </div>
  )
}

function UploadForm({ kind, onDone }: { kind: Kind; onDone: (log: ImportLog) => void }) {
  const [file, setFile] = useState<File | null>(null)
  const [busy, setBusy] = useState(false)
  const [result, setResult] = useState<ImportLog | null>(null)
  const [error, setError] = useState<string | null>(null)

  const upload = async () => {
    if (!file) return
    setBusy(true); setError(null)
    try {
      const log = await api.upload(kind, file)
      setResult(log)
      onDone(log)
    } catch (e) {
      setError((e as Error).message)
    } finally {
      setBusy(false)
    }
  }

  const title = kind === 'production' ? 'Production data' : 'Inspection / rejection data'

  return (
    <div className="generate">
      <div>
        <h3>{title}</h3>
        <p className="note">{HELP[kind]}</p>
      </div>
      <div className="upload-row">
        <input type="file" accept=".csv,.xlsx" aria-label={`${title} file`} onChange={e => { setFile(e.target.files?.[0] ?? null); setResult(null) }} />
      </div>
      <div className="upload-row">
        <button type="button" className="btn primary" disabled={!file || busy} onClick={upload}>{busy ? 'Importing…' : 'Import'}</button>
        <a className="small" href={`/api/imports/template/${kind}.csv`}>Blank template</a>
      </div>
      {error && <div className="banner banner-bad" role="alert">{error}</div>}
      {result && (
        <div className={`banner ${result.status === 'SUCCESS' ? 'banner-ok' : result.status === 'PARTIAL' ? 'banner-warn' : 'banner-bad'}`} role="status">
          {fmt.int(result.loadedRows)} rows loaded, {fmt.int(result.duplicateRows)} already present, {fmt.int(result.errorRows)} rejected.
        </div>
      )}
    </div>
  )
}
