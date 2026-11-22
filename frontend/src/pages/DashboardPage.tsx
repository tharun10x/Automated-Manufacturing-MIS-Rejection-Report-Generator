import { useEffect, useMemo, useState } from 'react'
import ReactECharts from 'echarts-for-react'
import { api, fmt, iso, type Dashboard, type Department, type Product } from '../api'

type Preset = '7d' | '30d' | 'lastWeek' | 'lastMonth' | '90d' | 'custom'

const PRESETS: { key: Preset; label: string }[] = [
  { key: '7d', label: 'Last 7 days' },
  { key: 'lastWeek', label: 'Last full week' },
  { key: '30d', label: 'Last 30 days' },
  { key: 'lastMonth', label: 'Last full month' },
  { key: '90d', label: 'Last 90 days' },
  { key: 'custom', label: 'Custom' },
]

function presetRange(p: Preset, anchor: Date): [string, string] {
  const d = new Date(anchor)
  const back = (n: number) => { const x = new Date(d); x.setDate(x.getDate() - n); return x }
  switch (p) {
    case '7d': return [iso(back(6)), iso(d)]
    case '30d': return [iso(back(29)), iso(d)]
    case '90d': return [iso(back(89)), iso(d)]
    case 'lastWeek': {
      const dow = (d.getDay() + 6) % 7 // Monday = 0
      const end = back(dow + 1)
      const start = new Date(end); start.setDate(end.getDate() - 6)
      return [iso(start), iso(end)]
    }
    case 'lastMonth': {
      const start = new Date(d.getFullYear(), d.getMonth() - 1, 1)
      const end = new Date(d.getFullYear(), d.getMonth(), 0)
      return [iso(start), iso(end)]
    }
    default: return [iso(back(29)), iso(d)]
  }
}

const THRESHOLD = 5 // % rejection highlighted; matches mis.alerts.rejection-threshold-pct

export default function DashboardPage({ latestDate }: { latestDate: string | null }) {
  const anchor = useMemo(() => (latestDate ? new Date(latestDate) : new Date(Date.now() - 864e5)), [latestDate])
  const [preset, setPreset] = useState<Preset>('30d')
  const [[from, to], setRange] = useState<[string, string]>(() => presetRange('30d', anchor))
  const [dept, setDept] = useState('')
  const [part, setPart] = useState('')
  const [departments, setDepartments] = useState<Department[]>([])
  const [products, setProducts] = useState<Product[]>([])
  const [data, setData] = useState<Dashboard | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(false)

  useEffect(() => {
    api.departments().then(setDepartments).catch(() => {})
    api.products().then(setProducts).catch(() => {})
  }, [])

  useEffect(() => { if (preset !== 'custom') setRange(presetRange(preset, anchor)) }, [preset, anchor])

  useEffect(() => {
    setLoading(true)
    api.dashboard(from, to, dept || undefined, part || undefined)
      .then(d => { setData(d); setError(null) })
      .catch(e => setError(e.message))
      .finally(() => setLoading(false))
  }, [from, to, dept, part])

  return (
    <div className="stack">
      <section className="card filters">
        <label>Period
          <select value={preset} onChange={e => setPreset(e.target.value as Preset)}>
            {PRESETS.map(p => <option key={p.key} value={p.key}>{p.label}</option>)}
          </select>
        </label>
        <label>From<input type="date" value={from} onChange={e => { setPreset('custom'); setRange([e.target.value, to]) }} /></label>
        <label>To<input type="date" value={to} onChange={e => { setPreset('custom'); setRange([from, e.target.value]) }} /></label>
        <label>Department
          <select value={dept} onChange={e => setDept(e.target.value)}>
            <option value="">All departments</option>
            {departments.map(d => <option key={d.code} value={d.code}>{d.name}</option>)}
          </select>
        </label>
        <label>Part
          <select value={part} onChange={e => setPart(e.target.value)}>
            <option value="">All parts</option>
            {products.map(p => <option key={p.partNo} value={p.partNo}>{p.partNo} · {p.name}</option>)}
          </select>
        </label>
        {(dept || part) && <button className="btn ghost" onClick={() => { setDept(''); setPart('') }}>Clear filters</button>}
        {loading && <span className="muted">Loading…</span>}
      </section>

      {error && <div className="banner banner-bad">{error}</div>}
      {data && <DashboardBody data={data} onPickPart={setPart} dept={dept} />}
    </div>
  )
}

function delta(now: number, before: number, unit: 'pts' | '%', goodWhenDown: boolean) {
  if (!before) return null
  const d = unit === 'pts' ? now - before : ((now - before) * 100) / before
  const good = goodWhenDown ? d <= 0 : d >= 0
  return <span className={good ? 'delta good' : 'delta bad'}>{d >= 0 ? '▲' : '▼'} {Math.abs(d).toFixed(unit === 'pts' ? 2 : 1)}{unit === 'pts' ? ' pts' : '%'} vs prev</span>
}

function DashboardBody({ data, onPickPart, dept }: { data: Dashboard; onPickPart: (p: string) => void; dept: string }) {
  const showMachines = dept === 'MCS'
  const { production: p, quality: q, previousQuality: pq, previousProduction: pp } = data
  const yieldPct = p.pouredKg ? (q.goodKg * 100) / p.pouredKg : 0

  const tiles = [
    { label: 'Produced', value: fmt.int(p.produced), extra: delta(p.produced, pp.produced, '%', false) },
    { label: 'Plan achievement', value: fmt.pct(p.achievementPct), alert: p.achievementPct < 90 && p.planned > 0 },
    { label: 'Metal poured', value: dept === 'MCS' ? 'Foundry only' : fmt.tonnes(p.pouredKg) },
    // Yield = good casting weight / metal poured; only meaningful for the foundry on its own
    { label: 'Casting yield', value: dept === 'FDY' && p.pouredKg ? fmt.pct(yieldPct) : 'Foundry only' },
    { label: 'Rejection %', value: fmt.pct(q.rejectionPct), alert: q.rejectionPct > THRESHOLD, extra: delta(q.rejectionPct, pq.rejectionPct, 'pts', true) },
    { label: 'Rejected qty', value: fmt.int(q.rejected) },
    { label: 'Rejection PPM', value: fmt.int(q.ppm) },
    { label: 'Cost of rejection', value: fmt.money(q.cost), extra: delta(q.cost, pq.cost, '%', true) },
  ]

  const days = data.daily.filter(d => d.planned || d.inspected)
  const trendOption = {
    tooltip: { trigger: 'axis' },
    legend: { data: ['Planned', 'Produced', 'Rejection %'], bottom: 0 },
    grid: { left: 48, right: 48, top: 24, bottom: 48 },
    xAxis: { type: 'category', data: days.map(d => d.date.slice(5)) },
    yAxis: [
      { type: 'value', name: 'Qty', splitLine: { lineStyle: { color: '#eef0f3' } } },
      { type: 'value', name: 'Rej %', axisLabel: { formatter: '{value}%' }, splitLine: { show: false } },
    ],
    series: [
      { name: 'Planned', type: 'bar', data: days.map(d => d.planned), itemStyle: { color: '#c9d6e8' } },
      { name: 'Produced', type: 'bar', data: days.map(d => d.produced), itemStyle: { color: '#1f3a5f' } },
      {
        name: 'Rejection %', type: 'line', yAxisIndex: 1, smooth: true, symbol: 'none',
        data: days.map(d => d.rejectionPct), itemStyle: { color: '#d9480f' },
        markLine: { silent: true, symbol: 'none', data: [{ yAxis: THRESHOLD }], lineStyle: { type: 'dashed', color: '#d9480f' }, label: { formatter: `${THRESHOLD}% limit`, position: 'insideEndTop' } },
      },
    ],
  }

  let cum = 0
  const paretoTop = data.pareto.slice(0, 10)
  const paretoOption = {
    tooltip: { trigger: 'axis' },
    grid: { left: 48, right: 48, top: 24, bottom: 64 },
    xAxis: { type: 'category', data: paretoTop.map(d => d.description), axisLabel: { interval: 0, rotate: 30 } },
    yAxis: [
      { type: 'value', name: 'Rejected', splitLine: { lineStyle: { color: '#eef0f3' } } },
      { type: 'value', name: 'Cum %', max: 100, axisLabel: { formatter: '{value}%' }, splitLine: { show: false } },
    ],
    series: [
      { name: 'Rejected', type: 'bar', data: paretoTop.map(d => d.rejected), itemStyle: { color: '#1f3a5f' } },
      { name: 'Cumulative %', type: 'line', yAxisIndex: 1, symbolSize: 6, itemStyle: { color: '#d9480f' },
        data: paretoTop.map(d => { cum += d.rejected; return q.rejected ? +(cum * 100 / q.rejected).toFixed(1) : 0 }) },
    ],
  }

  const products = [...data.products].sort((a, b) => b.rejectionPct - a.rejectionPct)

  return (
    <>
      <section className="tiles">
        {tiles.map(t => (
          <div key={t.label} className={t.alert ? 'tile alert' : 'tile'}>
            <div className="tile-label">{t.label}</div>
            <div className="tile-value">{t.value}</div>
            <div className="tile-extra">{t.extra}</div>
          </div>
        ))}
      </section>

      <section className="grid-2">
        <div className="card">
          <h3>Daily production and rejection</h3>
          {days.length ? <ReactECharts option={trendOption} style={{ height: 300 }} notMerge /> : <Empty />}
        </div>
        <div className="card">
          <h3>Defect Pareto</h3>
          {paretoTop.length ? <ReactECharts option={paretoOption} style={{ height: 300 }} notMerge /> : <Empty />}
        </div>
      </section>

      <section className="card">
        <h3>Product-wise <span className="muted small">click a row to drill into that part · red = rejection above {THRESHOLD}%</span></h3>
        <div className="table-wrap">
          <table>
            <thead><tr>
              <th>Part</th><th>Name</th><th className="num">Planned</th><th className="num">Produced</th><th className="num">Ach %</th>
              <th className="num">Inspected</th><th className="num">Rejected</th><th className="num">Rej %</th><th className="num">Cost</th>
            </tr></thead>
            <tbody>
              {products.map(r => (
                <tr key={r.partNo} className={r.rejectionPct > THRESHOLD ? 'row-alert clickable' : 'clickable'} onClick={() => onPickPart(r.partNo)}>
                  <td>{r.partNo}</td><td>{r.name}</td><td className="num">{fmt.int(r.planned)}</td><td className="num">{fmt.int(r.produced)}</td>
                  <td className="num">{fmt.pct(r.achievementPct)}</td><td className="num">{fmt.int(r.inspected)}</td>
                  <td className="num">{fmt.int(r.rejected)}</td><td className="num"><b>{fmt.pct(r.rejectionPct)}</b></td><td className="num">{fmt.money(r.cost)}</td>
                </tr>
              ))}
              {!products.length && <tr><td colSpan={9} className="muted">No data for this period.</td></tr>}
            </tbody>
          </table>
        </div>
      </section>

      {showMachines && (
        <section className="card">
          <h3>Machine-wise output</h3>
          <div className="table-wrap">
            <table>
              <thead><tr><th>Machine</th><th>Name</th><th className="num">Planned</th><th className="num">Produced</th><th className="num">Ach %</th><th className="num">Days with entries</th></tr></thead>
              <tbody>
                {data.machines.map(m => (
                  <tr key={m.code}><td>{m.code}</td><td>{m.name}</td><td className="num">{fmt.int(m.planned)}</td><td className="num">{fmt.int(m.produced)}</td>
                    <td className="num">{fmt.pct(m.achievementPct)}</td><td className="num">{m.daysRun}</td></tr>
                ))}
              </tbody>
            </table>
          </div>
        </section>
      )}
    </>
  )
}

function Empty() {
  return <div className="empty">No data for this period.</div>
}
