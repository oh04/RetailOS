import { useCallback, useEffect, useRef, useState } from 'react'
import { apiJson, errorMessage } from './api'
import { today } from './dates'
import type { DashboardSummary } from './types'

export default function SummaryPanel({ refreshVersion, compact=false, onNavigate = () => {} }: { refreshVersion: number; compact?:boolean; onNavigate?: (target: string) => void }) {
  const [asOf, setAsOf] = useState(today)
  const [stock, setStock] = useState<{ floorUnits: number; backroomUnits: number; lowStockCount: number; priorityCount: number } | null>(null)
  const [data, setData] = useState<DashboardSummary | null>(null)
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(false)
  const applied = useRef({ asOf: today(), threshold: '10' })
  const request = useRef<AbortController | null>(null)
  const load = useCallback(async () => {
    request.current?.abort()
    const controller = new AbortController()
    request.current = controller
    setLoading(true)
    setError('')
    try {
      const result = await apiJson<DashboardSummary>(`/api/dashboard?${new URLSearchParams(applied.current)}`, { signal: controller.signal })
      const counts = await apiJson<{ floorUnits: number; backroomUnits: number; lowStockCount: number; priorityCount: number }>('/api/backroom/summary', { signal: controller.signal })
      if (!controller.signal.aborted) { setData(result); setStock(counts) }
    } catch (error) {
      if (!controller.signal.aborted) setError(errorMessage(error))
    } finally {
      if (!controller.signal.aborted) setLoading(false)
    }
  }, [])
  // Fetch the dashboard on mount and after successful mutations.
  // eslint-disable-next-line react-hooks/set-state-in-effect
  useEffect(() => { void load(); return () => request.current?.abort() }, [load, refreshVersion])
  return <section>
    {!compact&&<h2>Store overview</h2>}
    {!compact&&<form className="product-form" onSubmit={event => { event.preventDefault(); applied.current = { asOf, threshold: '10' }; void load() }}>
      <label>As of<input type="date" required value={asOf} onChange={event => setAsOf(event.target.value)} /></label>
      <button disabled={loading}>Load summary</button>
    </form>}
    {error && <p role="alert">{error}</p>}
    {data && <>{!compact&&<p>As of {data.asOf}</p>}<div className="summary-grid">
      {Object.entries({ Products: data.inventory.productCount, 'Total units': (stock?.floorUnits ?? 0) + (stock?.backroomUnits ?? 0), 'Low stock': stock?.lowStockCount ?? 0, 'Priority pulls': stock?.priorityCount ?? 0, Tasks: data.tasks.totalTasks, 'To do': data.tasks.todoTasks, 'In progress': data.tasks.inProgressTasks, Completed: data.tasks.completedTasks, Overdue: data.tasks.overdueTasks }).filter(([label])=>!compact||!['Tasks','In progress','Completed'].includes(label)).map(([label, count]) => <button type="button" className="summary-card" key={label} aria-label={label} onClick={() => onNavigate(({ Products: 'inventory', 'Total units': 'inventory', 'Low stock': 'lowStock', 'Priority pulls': 'priorities', Tasks: 'tasks', 'To do': 'TODO', 'In progress': 'IN_PROGRESS', Completed: 'DONE', Overdue: 'overdue' } as Record<string,string>)[label])}><span className="summary-label">{label}</span><span className="summary-value">{count}</span></button>)}
    </div></>}
  </section>
}
