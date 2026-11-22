import { useCallback, useEffect, useState } from 'react'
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
        <div className="brand">
          <span className="brand-mark">MIS</span>
          <div>
            <div className="brand-title">Manufacturing MIS</div>
            <div className="brand-sub">Foundry · Machine Shop · Rejection</div>
          </div>
        </div>
        <nav className="tabs">
          {TABS.map(t => (
            <button key={t.key} className={tab === t.key ? 'tab active' : 'tab'} onClick={() => setTab(t.key)}>
              {t.label}
            </button>
          ))}
        </nav>
      </header>

      <FreshnessBanner freshness={freshness} apiDown={apiDown} onImport={() => setTab('imports')} />

      <main className="content">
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
    return <div className="banner banner-bad">Cannot reach the backend at /api. Start it with <code>mvn spring-boot:run</code> in the backend folder.</div>
  }
  if (!freshness) return null
  if (!freshness.latestProductionDate) {
    return (
      <div className="banner banner-warn">
        No PMS data loaded yet. <button className="link" onClick={onImport}>Import production and inspection files</button> to get started.
      </div>
    )
  }
  const missing = freshness.missingShifts
  const byDay = new Map<string, string[]>()
  missing.forEach(m => byDay.set(`${m.date} ${m.deptCode}`, [...(byDay.get(`${m.date} ${m.deptCode}`) ?? []), m.shift]))
  return (
    <div className={missing.length ? 'banner banner-warn' : 'banner banner-ok'}>
      PMS data loaded up to <b>{fmt.date(freshness.latestProductionDate)}</b> (production) and{' '}
      <b>{fmt.date(freshness.latestInspectionDate)}</b> (inspection). Last import {fmt.dateTime(freshness.lastImportAt)}.
      {missing.length > 0 && (
        <span>
          {' '}Missing shift entries in the last 7 days:{' '}
          {[...byDay.entries()].slice(0, 6).map(([k, shifts]) => `${k} (shift ${shifts.join(', ')})`).join('; ')}
          {byDay.size > 6 && ` and ${byDay.size - 6} more`}. Reports for these days will be incomplete.
        </span>
      )}
    </div>
  )
}
