import { useEffect, useRef, useState, type FormEvent } from 'react'
import { api } from './api'

const MIN = 8
const MAX = 72

/** Modal dialog for the signed-in user to change their own password (local MIS accounts only). */
export default function ChangePasswordDialog({ open, onClose }: { open: boolean; onClose: () => void }) {
  const ref = useRef<HTMLDialogElement>(null)
  const [current, setCurrent] = useState('')
  const [next, setNext] = useState('')
  const [confirm, setConfirm] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [done, setDone] = useState(false)
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    const d = ref.current
    if (!d) return
    if (open && !d.open) {
      setCurrent(''); setNext(''); setConfirm(''); setError(null); setDone(false)
      d.showModal()
    } else if (!open && d.open) {
      d.close()
    }
  }, [open])

  // Checked as the user types; the server applies the same rules.
  const problem =
    next.length > 0 && next.length < MIN ? `New password must be at least ${MIN} characters.`
    : next.length > MAX ? `New password must be at most ${MAX} characters.`
    : next.length > 0 && next === current ? 'New password must be different from the current one.'
    : confirm.length > 0 && confirm !== next ? 'The two new passwords do not match.'
    : null
  const ready = !!current && next.length >= MIN && confirm === next && !problem

  const submit = async (e: FormEvent) => {
    e.preventDefault()
    if (!ready) return
    setBusy(true)
    setError(null)
    try {
      await api.changePassword(current, next)
      setDone(true)
    } catch (err) {
      setError((err as Error).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <dialog ref={ref} className="dialog" aria-labelledby="pw-title" onClose={onClose}>
      <form onSubmit={submit} noValidate>
        <h2 id="pw-title">Change password</h2>
        {done ? (
          <>
            <div className="banner banner-ok" role="status">Your password has been changed. Use the new password next time you sign in.</div>
            <div className="actions">
              <button type="button" className="btn primary" onClick={onClose} autoFocus>Done</button>
            </div>
          </>
        ) : (
          <>
            <label className="block">Current password
              <input type="password" autoComplete="current-password" value={current} autoFocus
                onChange={e => setCurrent(e.target.value)} />
            </label>
            <label className="block">New password
              <input type="password" autoComplete="new-password" value={next} aria-describedby="pw-rule"
                onChange={e => setNext(e.target.value)} />
            </label>
            <p id="pw-rule" className="note small">At least {MIN} characters. A short sentence is easier to remember than random symbols.</p>
            <label className="block">Confirm new password
              <input type="password" autoComplete="new-password" value={confirm}
                onChange={e => setConfirm(e.target.value)} />
            </label>
            {(problem || error) && <div className="banner banner-bad" role="alert">{error ?? problem}</div>}
            <div className="actions">
              <button type="submit" className="btn primary" disabled={!ready || busy}>{busy ? 'Saving…' : 'Save new password'}</button>
              <button type="button" className="btn" onClick={onClose}>Cancel</button>
            </div>
          </>
        )}
      </form>
    </dialog>
  )
}
