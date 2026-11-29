import { useCallback, useEffect, useState, type ReactNode } from 'react'
import { api, fmt, type Freshness } from './api'
import DashboardPage from './pages/DashboardPage'
import ReportsPage from './pages/ReportsPage'
import ImportsPage from './pages/ImportsPage'
import SettingsPage from './pages/SettingsPage'

type Tab = 'dashboard' | 'reports' | 'imports' | 'settings'

const TABS: { key: Tab; label: string }[] = [
  { key: 'dashboard', label: 'Dashboard' },
  { key: 'reports', label: 'Reports' },
  { key: 'imports', label: 'PMS Data Import' },
  { key: 'settings', label: 'Distribution' },
]

export default function App() {
  const [tab, setTab] = useState<Tab>('dashboard')
  const [freshness, setFreshness] = useState<Freshness | null>(null)
  const [apiDown, setApiDown] = useState(false)

  const refreshFreshness = useCallback(() => {
    api.freshness().then(f => { setFreshness(f); setApiDown(false) }).catch(() => setApiDown(true))
  }, [])

  useEffect(refreshFreshness, [refreshFreshness])

  return (
    <div className="app">
      <header className="topbar">
        <div className="topbar-inner">
          <div className="brand">
            <span className="brand-title">Manufacturing MIS</span>
            <span className="brand-sub">Foundry, Machine Shop and Rejection reports</span>
          </div>
          <nav className="tabs" aria-label="Screens">
            {TABS.map(t => (
              <button key={t.key} type="button" className={tab === t.key ? 'tab active' : 'tab'}
                aria-current={tab === t.key ? 'page' : undefined} onClick={() => setTab(t.key)}>
                {t.label}
              </button>
            ))}
          </nav>
        </div>
      </header>

      <FreshnessBanner freshness={freshness} apiDown={apiDown} onImport={() => setTab('imports')} />

      <main className="content">
        <div className="page-head"><h1>{TABS.find(t => t.key === tab)?.label}</h1></div>
        {tab === 'dashboard' && <DashboardPage latestDate={freshness?.latestProductionDate ?? null} />}
        {tab === 'reports' && <ReportsPage />}
        {tab === 'imports' && <ImportsPage onImported={refreshFreshness} />}
        {tab === 'settings' && <SettingsPage />}
      </main>
    </div>
  )
}

function FreshnessBanner({ freshness, apiDown, onImport }: { freshness: Freshness | null; apiDown: boolean; onImport: () => void }) {
  if (apiDown) {
    return <Strip kind="bad">Cannot reach the backend at /api. Start it with <code>mvn spring-boot:run</code> in the backend folder.</Strip>
  }
  if (!freshness) return null
  if (!freshness.latestProductionDate) {
    return (
      <Strip kind="warn">
        No PMS data loaded yet. <button type="button" className="link" onClick={onImport}>Import production and inspection files</button> to get started.
      </Strip>
    )
  }
  const missing = freshness.missingShifts
  const byDay = new Map<string, string[]>()
  missing.forEach(m => byDay.set(`${m.date} ${m.deptCode}`, [...(byDay.get(`${m.date} ${m.deptCode}`) ?? []), m.shift]))
  return (
    <Strip kind={missing.length ? 'warn' : 'ok'}>
      PMS data loaded up to <b>{fmt.date(freshness.latestProductionDate)}</b> (production) and{' '}
      <b>{fmt.date(freshness.latestInspectionDate)}</b> (inspection). Last import {fmt.dateTime(freshness.lastImportAt)}.
      {missing.length > 0 && (
        <span>
          {' '}Missing shift entries in the last 7 days:{' '}
          {[...byDay.entries()].slice(0, 6).map(([k, shifts]) => `${k} (shift ${shifts.join(', ')})`).join('; ')}
          {byDay.size > 6 && ` and ${byDay.size - 6} more`}. Reports for these days will be incomplete.
        </span>
      )}
    </Strip>
  )
}

function Strip({ kind, children }: { kind: 'ok' | 'warn' | 'bad'; children: ReactNode }) {
  return (
    <div className={`status-strip banner-${kind}`} role={kind === 'bad' ? 'alert' : 'status'}>
      <div className="status-strip-inner">{children}</div>
    </div>
  )
}
