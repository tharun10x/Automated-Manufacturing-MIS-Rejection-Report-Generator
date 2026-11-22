// Typed client for the Spring Boot API. Shapes mirror the backend records.

export interface Department { id: number; code: string; name: string; type: 'FOUNDRY' | 'MACHINE_SHOP' }
export interface Product { id: number; partNo: string; name: string; material: string; unitWeightKg: number; unitCost: number }

export interface ProductionTotals { planned: number; produced: number; pouredKg: number; achievementPct: number }
export interface QualityTotals {
  inspected: number; accepted: number; rejected: number; reworked: number
  rejectedKg: number; goodKg: number; cost: number
  rejectionPct: number; reworkPct: number; rejectionPctByWeight: number; ppm: number
}
export interface DailyStat { date: string; planned: number; produced: number; pouredKg: number; inspected: number; rejected: number; rejectionPct: number }
export interface DefectStat { code: string; description: string; category: string; rejected: number; weightKg: number; cost: number }
export interface ProductStat {
  partNo: string; name: string; planned: number; produced: number; pouredKg: number
  inspected: number; rejected: number; reworked: number; rejectedKg: number; cost: number
  rejectionPct: number; achievementPct: number
}
export interface MachineStat { code: string; name: string; planned: number; produced: number; daysRun: number; achievementPct: number }

export interface Dashboard {
  production: ProductionTotals; quality: QualityTotals
  previousQuality: QualityTotals; previousProduction: ProductionTotals
  daily: DailyStat[]; pareto: DefectStat[]; products: ProductStat[]; machines: MachineStat[]
}

export interface Freshness {
  latestProductionDate: string | null; latestInspectionDate: string | null; lastImportAt: string | null
  missingShifts: { date: string; shift: string; deptCode: string }[]
}

export interface ImportLog {
  id: number; importType: string; fileName: string; source: string; startedAt: string; finishedAt: string
  totalRows: number; loadedRows: number; duplicateRows: number; errorRows: number; status: string
}
export interface ImportError { id: number; lineNo: number; rawLine: string; message: string }

export type ReportTypeKey = 'WEEKLY_FOUNDRY' | 'WEEKLY_MACHINE_SHOP' | 'MONTHLY_REJECTION'
export interface ReportTypeInfo { type: ReportTypeKey; title: string; fixedDept: string | null; defaultFrom: string; defaultTo: string }
export interface ReportRun {
  id: number; reportType: ReportTypeKey; periodFrom: string; periodTo: string; departmentCode: string | null; partNo: string | null
  status: 'DRAFT' | 'APPROVED' | 'FAILED'; triggerType: string; excelFile: string; pdfFile: string; summary: string | null
  remarks: string | null; generatedBy: string; generatedAt: string; approvedBy: string | null; approvedAt: string | null
  emailed: boolean; message: string | null
}
export interface Recipient { id: number; reportType: ReportTypeKey; email: string; active: boolean }

async function request<T>(url: string, init?: RequestInit): Promise<T> {
  const res = await fetch(url, init)
  if (!res.ok) {
    let msg = `${res.status} ${res.statusText}`
    try { msg = (await res.json()).error ?? msg } catch { /* not JSON */ }
    throw new Error(msg)
  }
  const text = await res.text()
  return (text ? JSON.parse(text) : undefined) as T
}

const qs = (params: Record<string, string | undefined>) =>
  new URLSearchParams(Object.entries(params).filter(([, v]) => v) as [string, string][]).toString()

export const api = {
  departments: () => request<Department[]>('/api/masters/departments'),
  products: () => request<Product[]>('/api/masters/products'),
  freshness: () => request<Freshness>('/api/data/freshness'),
  dashboard: (from: string, to: string, dept?: string, part?: string) =>
    request<Dashboard>(`/api/dashboard?${qs({ from, to, dept, part })}`),

  imports: () => request<ImportLog[]>('/api/imports'),
  importErrors: (id: number) => request<ImportError[]>(`/api/imports/${id}/errors`),
  upload: (type: 'production' | 'inspection', file: File) => {
    const body = new FormData()
    body.append('file', file)
    return request<ImportLog>(`/api/imports/${type}`, { method: 'POST', body })
  },

  reportTypes: () => request<ReportTypeInfo[]>('/api/reports/types'),
  runs: () => request<ReportRun[]>('/api/reports/runs'),
  generate: (type: ReportTypeKey, from: string, to: string, dept?: string, part?: string, user?: string) =>
    request<ReportRun>(`/api/reports/${type}/generate?${qs({ from, to, dept, part, user })}`, { method: 'POST' }),
  signOff: (id: number, remarks: string, approvedBy?: string) =>
    request<ReportRun>(`/api/reports/runs/${id}/sign-off`, {
      method: 'PUT', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ remarks, approvedBy }),
    }),
  downloadUrl: (id: number, format: 'pdf' | 'excel') => `/api/reports/runs/${id}/download?format=${format}`,
  runSchedule: (job: 'weekly' | 'monthly') => request<ReportRun[]>(`/api/schedule/run-now?job=${job}`, { method: 'POST' }),

  recipients: () => request<Recipient[]>('/api/schedule/recipients'),
  addRecipient: (reportType: ReportTypeKey, email: string) =>
    request<Recipient>('/api/schedule/recipients', {
      method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ reportType, email }),
    }),
  removeRecipient: (id: number) => request<void>(`/api/schedule/recipients/${id}`, { method: 'DELETE' }),
}

// ---------- formatting helpers shared by pages

export const fmt = {
  int: (n: number) => Math.round(n ?? 0).toLocaleString('en-IN'),
  pct: (n: number) => `${(n ?? 0).toFixed(2)}%`,
  money: (n: number) => `₹${Math.round(n ?? 0).toLocaleString('en-IN')}`,
  tonnes: (kg: number) => `${((kg ?? 0) / 1000).toLocaleString('en-IN', { maximumFractionDigits: 2 })} t`,
  date: (iso: string | null) => (iso ? new Date(iso).toLocaleDateString('en-GB', { day: '2-digit', month: 'short', year: 'numeric' }) : '—'),
  dateTime: (iso: string | null) =>
    iso ? new Date(iso).toLocaleString('en-GB', { day: '2-digit', month: 'short', hour: '2-digit', minute: '2-digit' }) : '—',
}

export const REPORT_LABEL: Record<ReportTypeKey, string> = {
  WEEKLY_FOUNDRY: 'Weekly Foundry',
  WEEKLY_MACHINE_SHOP: 'Weekly Machine Shop',
  MONTHLY_REJECTION: 'Monthly Rejection',
}

/** ISO yyyy-mm-dd in local time (toISOString would shift the day in IST). */
export function iso(d: Date): string {
  const p = (n: number) => String(n).padStart(2, '0')
  return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())}`
}
