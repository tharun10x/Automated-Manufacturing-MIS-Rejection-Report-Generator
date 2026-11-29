import { useEffect, useMemo, useState, type ReactNode } from 'react'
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

/** ECharts cannot read CSS variables: resolve the chart tokens once, as rgb() strings zrender can parse. */
function readChartTokens() {
  const css = getComputedStyle(document.documentElement)
  const ctx = document.createElement('canvas').getContext('2d', { willReadFrequently: true })
  const rgb = (name: string) => {
    const value = css.getPropertyValue(name).trim()
    if (!ctx || !value) return value
    ctx.clearRect(0, 0, 1, 1)
    ctx.fillStyle = value
    ctx.fillRect(0, 0, 1, 1)
    const [r, g, b] = ctx.getImageData(0, 0, 1, 1).data
    return `rgb(${r}, ${g}, ${b})`
  }
  return {
    planned: rgb('--chart-planned'),
    produced: rgb('--chart-produced'),
    line: rgb('--chart-line'),
    limit: rgb('--chart-limit'),
    grid: rgb('--color-rule'),
    axis: rgb('--color-muted'),
    ink: rgb('--color-ink'),
    font: css.getPropertyValue('--font-body').trim(),
  }
}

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
      <section className="toolbar" aria-label="Filters">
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
            {products.map(p => <option key={p.partNo} value={p.partNo}>{p.partNo}, {p.name}</option>)}
          </select>
        </label>
        {(dept || part) && <button type="button" className="btn" onClick={() => { setDept(''); setPart('') }}>Clear filters</button>}
        <span className="status muted small" role="status">{loading ? 'Loading…' : ''}</span>
      </section>

      {error && <div className="banner banner-bad" role="alert">{error}</div>}
      {data && <DashboardBody data={data} onPickPart={setPart} dept={dept} selectedPart={part} />}
    </div>
  )
}

function delta(now: number, before: number, unit: 'pts' | '%', goodWhenDown: boolean) {
  if (!before) return null
  const d = unit === 'pts' ? now - before : ((now - before) * 100) / before
  const good = goodWhenDown ? d <= 0 : d >= 0
  return <span className={good ? 'delta good' : 'delta bad'}>{d >= 0 ? '▲' : '▼'} {Math.abs(d).toFixed(unit === 'pts' ? 2 : 1)}{unit === 'pts' ? ' pts' : '%'} vs prev</span>
}

function DashboardBody({ data, onPickPart, dept, selectedPart }: { data: Dashboard; onPickPart: (p: string) => void; dept: string; selectedPart: string }) {
  const c = useMemo(readChartTokens, [])
  const axisText = { color: c.axis, fontFamily: c.font }
  const showMachines = dept === 'MCS'
  const { production: p, quality: q, previousQuality: pq, previousProduction: pp } = data
  const yieldPct = p.pouredKg ? (q.goodKg * 100) / p.pouredKg : 0

  const tiles: { label: string; value: string; alert?: boolean; note?: string; extra?: ReactNode }[] = [
    { label: 'Produced', value: fmt.int(p.produced), extra: delta(p.produced, pp.produced, '%', false) },
    { label: 'Plan achievement', value: fmt.pct(p.achievementPct), alert: p.achievementPct < 90 && p.planned > 0, note: 'Under 90%' },
    { label: 'Metal poured', value: dept === 'MCS' ? 'Foundry only' : fmt.tonnes(p.pouredKg) },
    // Yield = good casting weight / metal poured; only meaningful for the foundry on its own
    { label: 'Casting yield', value: dept === 'FDY' && p.pouredKg ? fmt.pct(yieldPct) : 'Foundry only' },
    { label: 'Rejection %', value: fmt.pct(q.rejectionPct), alert: q.rejectionPct > THRESHOLD, note: `Over ${THRESHOLD}% limit`, extra: delta(q.rejectionPct, pq.rejectionPct, 'pts', true) },
    { label: 'Rejected qty', value: fmt.int(q.rejected) },
    { label: 'Rejection PPM', value: fmt.int(q.ppm) },
    { label: 'Cost of rejection', value: fmt.money(q.cost), extra: delta(q.cost, pq.cost, '%', true) },
  ]

  const days = data.daily.filter(d => d.planned || d.inspected)
  const trendOption = {
    textStyle: { fontFamily: c.font, color: c.ink },
    tooltip: { trigger: 'axis' },
    legend: { data: ['Planned', 'Produced', 'Rejection %'], bottom: 0, textStyle: axisText },
    grid: { left: 48, right: 48, top: 24, bottom: 48 },
    xAxis: { type: 'category', data: days.map(d => d.date.slice(5)), axisLabel: axisText, axisLine: { lineStyle: { color: c.grid } } },
    yAxis: [
      { type: 'value', name: 'Qty', nameTextStyle: axisText, axisLabel: axisText, splitLine: { lineStyle: { color: c.grid } } },
      { type: 'value', name: 'Rej %', nameTextStyle: axisText, axisLabel: { ...axisText, formatter: '{value}%' }, splitLine: { show: false } },
    ],
    series: [
      { name: 'Planned', type: 'bar', data: days.map(d => d.planned), itemStyle: { color: c.planned } },
      { name: 'Produced', type: 'bar', data: days.map(d => d.produced), itemStyle: { color: c.produced } },
      {
        name: 'Rejection %', type: 'line', yAxisIndex: 1, smooth: true, symbol: 'none',
        data: days.map(d => d.rejectionPct), itemStyle: { color: c.line }, lineStyle: { width: 2 },
        markLine: {
          silent: true, symbol: 'none', data: [{ yAxis: THRESHOLD }],
          lineStyle: { type: 'dashed', color: c.limit },
          label: { formatter: `${THRESHOLD}% limit`, position: 'insideEndTop', color: c.limit, fontFamily: c.font },
        },
      },
    ],
  }

  let cum = 0
  const paretoTop = data.pareto.slice(0, 10)
  const paretoOption = {
    textStyle: { fontFamily: c.font, color: c.ink },
    tooltip: { trigger: 'axis' },
    grid: { left: 48, right: 48, top: 24, bottom: 64 },
    xAxis: { type: 'category', data: paretoTop.map(d => d.description), axisLabel: { ...axisText, interval: 0, rotate: 30 }, axisLine: { lineStyle: { color: c.grid } } },
    yAxis: [
      { type: 'value', name: 'Rejected', nameTextStyle: axisText, axisLabel: axisText, splitLine: { lineStyle: { color: c.grid } } },
      { type: 'value', name: 'Cum %', max: 100, nameTextStyle: axisText, axisLabel: { ...axisText, formatter: '{value}%' }, splitLine: { show: false } },
    ],
    series: [
      { name: 'Rejected', type: 'bar', data: paretoTop.map(d => d.rejected), itemStyle: { color: c.produced } },
      { name: 'Cumulative %', type: 'line', yAxisIndex: 1, symbolSize: 6, itemStyle: { color: c.line },
        data: paretoTop.map(d => { cum += d.rejected; return q.rejected ? +(cum * 100 / q.rejected).toFixed(1) : 0 }) },
    ],
  }

  const products = [...data.products].sort((a, b) => b.rejectionPct - a.rejectionPct)

  return (
    <>
      <dl className="figures" aria-label="Key figures">
        {tiles.map(t => (
          <div key={t.label} className={t.alert ? 'figure-cell alert' : 'figure-cell'}>
            <dt>{t.label}</dt>
            <dd className={t.value === 'Foundry only' ? 'figure-value is-na' : 'figure-value'}>{t.value}</dd>
            <dd className="figure-extra">
              {t.alert && t.note && <span className="alert-note">{t.note}</span>}
              {t.extra}
            </dd>
          </div>
        ))}
      </dl>

      <section className="grid-2">
        <div className="panel">
          <div className="panel-head"><h2>Daily production and rejection</h2></div>
          <div className="chart">{days.length ? <ReactECharts option={trendOption} style={{ height: 300 }} notMerge /> : <Empty />}</div>
        </div>
        <div className="panel">
          <div className="panel-head"><h2>Defect Pareto</h2></div>
          <div className="chart">{paretoTop.length ? <ReactECharts option={paretoOption} style={{ height: 300 }} notMerge /> : <Empty />}</div>
        </div>
      </section>

      <section className="panel">
        <div className="panel-head">
          <h2>Product-wise</h2>
          <p className="note">Click a row to drill into that part. Rows in red have rejection above {THRESHOLD}%.</p>
        </div>
        <div className="table-wrap">
          <table>
            <thead><tr>
              <th>Part</th><th>Name</th><th className="num">Planned</th><th className="num">Produced</th><th className="num">Ach %</th>
              <th className="num">Inspected</th><th className="num">Rejected</th><th className="num">Rej %</th><th className="num">Cost</th>
            </tr></thead>
            <tbody>
              {products.map(r => {
                const over = r.rejectionPct > THRESHOLD
                const selected = r.partNo === selectedPart
                const cls = ['clickable', over && 'row-alert', selected && 'is-selected'].filter(Boolean).join(' ')
                return (
                  <tr key={r.partNo} className={cls} tabIndex={0} aria-selected={selected}
                    onClick={() => onPickPart(r.partNo)}
                    onKeyDown={e => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); onPickPart(r.partNo) } }}>
                    <td>{r.partNo}</td><td>{r.name}</td><td className="num">{fmt.int(r.planned)}</td><td className="num">{fmt.int(r.produced)}</td>
                    <td className="num">{fmt.pct(r.achievementPct)}</td><td className="num">{fmt.int(r.inspected)}</td>
                    <td className="num">{fmt.int(r.rejected)}</td>
                    <td className="num rej"><b>{fmt.pct(r.rejectionPct)}</b>{over && <span className="visually-hidden"> (above {THRESHOLD}% limit)</span>}</td>
                    <td className="num">{fmt.money(r.cost)}</td>
                  </tr>
                )
              })}
              {!products.length && <tr><td colSpan={9} className="empty-row">No data for this period.</td></tr>}
            </tbody>
          </table>
        </div>
      </section>

      {showMachines && (
        <section className="panel">
          <div className="panel-head"><h2>Machine-wise output</h2></div>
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
