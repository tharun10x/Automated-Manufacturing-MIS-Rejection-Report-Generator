import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import { api, fmt, UNAUTHORIZED_EVENT, type Freshness, type Me, type Role } from './api'
import { atLeast, AuthContext, ROLE_LABEL, useAuth, type Auth } from './auth'
import DashboardPage from './pages/DashboardPage'
import ReportsPage from './pages/ReportsPage'
import ImportsPage from './pages/ImportsPage'
import SettingsPage from './pages/SettingsPage'
import UsersPage from './pages/UsersPage'
import LoginPage from './pages/LoginPage'
import ChangePasswordDialog from './ChangePasswordDialog'

type Tab = 'dashboard' | 'reports' | 'imports' | 'settings' | 'users'

/** Each tab and the lowest role that may open it (the backend enforces the same rules). */
const TABS: { key: Tab; label: string; role: Role }[] = [
  { key: 'dashboard', label: 'Dashboard', role: 'VIEWER' },
  { key: 'reports', label: 'Reports', role: 'VIEWER' },
  { key: 'imports', label: 'PMS Data Import', role: 'VIEWER' },
  { key: 'settings', label: 'Distribution', role: 'ADMIN' },
  { key: 'users', label: 'Users', role: 'ADMIN' },
]

export default function App() {
  const [user, setUser] = useState<Me | null>(null)
  const [checking, setChecking] = useState(true)

  useEffect(() => {
    api.me().then(setUser).catch(() => setUser(null)).finally(() => setChecking(false))
    const onUnauthorized = () => setUser(null)
    window.addEventListener(UNAUTHORIZED_EVENT, onUnauthorized)
    return () => window.removeEventListener(UNAUTHORIZED_EVENT, onUnauthorized)
  }, [])

  const auth = useMemo<Auth | null>(() => user && {
    user,
    can: (role: Role) => atLeast(user.role, role),
    logout: () => { api.logout().catch(() => {}).finally(() => setUser(null)) },
  }, [user])

  if (checking) return <div className="boot" aria-busy="true">Loading…</div>
  if (!auth) return <LoginPage onLogin={setUser} />
  return (
    <AuthContext.Provider value={auth}>
      <Shell />
    </AuthContext.Provider>
  )
}

function Shell() {
  const { user, can, logout } = useAuth()
  const tabs = TABS.filter(t => can(t.role))
  const [tab, setTab] = useState<Tab>('dashboard')
  const [freshness, setFreshness] = useState<Freshness | null>(null)
  const [apiDown, setApiDown] = useState(false)
  const [changingPassword, setChangingPassword] = useState(false)

  const refreshFreshness = useCallback(() => {
    api.freshness().then(f => { setFreshness(f); setApiDown(false) }).catch(() => setApiDown(true))
  }, [])

  useEffect(refreshFreshness, [refreshFreshness])

  return (
    <div className="app">
      <header className="topbar">
        <div className="topbar-inner">
          <div className="brand">
            <span className="brand-logo" role="img" aria-label="Sakthi Auto">
              <img className="brand-logo-mark" src="/sakthi-trident.png" alt="" width={30} height={44} />
              <span className="brand-logo-word" aria-hidden="true"><span>SAKTHI</span><span>AUTO</span></span>
            </span>
            <div className="brand-text">
              <span className="brand-title">Manufacturing MIS</span>
              <span className="brand-sub">Foundry, Machine Shop and Rejection reports</span>
            </div>
          </div>
          <nav className="tabs" aria-label="Screens">
            {tabs.map(t => (
              <button key={t.key} type="button" className={tab === t.key ? 'tab active' : 'tab'}
                aria-current={tab === t.key ? 'page' : undefined} onClick={() => setTab(t.key)}>
                {t.label}
              </button>
            ))}
          </nav>
          <div className="user-menu">
            <span className="user-name" title={user.username}>{user.displayName}<span className="user-role">{ROLE_LABEL[user.role]}</span></span>
            {user.localPassword && <button type="button" className="tab" onClick={() => setChangingPassword(true)}>Change password</button>}
            <button type="button" className="tab" onClick={logout}>Sign out</button>
          </div>
        </div>
      </header>

      <ChangePasswordDialog open={changingPassword} onClose={() => setChangingPassword(false)} />

      <FreshnessBanner freshness={freshness} apiDown={apiDown} onImport={() => setTab('imports')} />

      <main className="content">
        <div className="page-head"><h1>{TABS.find(t => t.key === tab)?.label}</h1></div>
        {tab === 'dashboard' && <DashboardPage latestDate={freshness?.latestProductionDate ?? null} />}
        {tab === 'reports' && <ReportsPage />}
        {tab === 'imports' && <ImportsPage onImported={refreshFreshness} />}
        {tab === 'settings' && can('ADMIN') && <SettingsPage />}
        {tab === 'users' && can('ADMIN') && <UsersPage />}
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
