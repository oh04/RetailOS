import { useEffect, useRef, useState } from 'react'
import { apiJson, errorMessage } from './api'
import { today, daysAfter } from './dates'
import type { InventoryAlerts } from './types'

export default function AlertsPanel() {
  const [asOf, setAsOf] = useState(today)
  const [through, setThrough] = useState(() => daysAfter(today(), 7))
  const [data, setData] = useState<InventoryAlerts | null>(null)
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(false)
  const request = useRef<AbortController | null>(null)
  useEffect(() => () => request.current?.abort(), [])
  // Results are explicit snapshots; run again after inventory or task changes.
  async function load() {
    request.current?.abort()
    const controller = new AbortController()
    request.current = controller
    setLoading(true); setError('')
    try {
      const result = await apiJson<InventoryAlerts>(`/api/alerts?${new URLSearchParams({ asOf, through, perProduct: 'true' })}`, { signal: controller.signal })
      if (!controller.signal.aborted) setData(result)
    } catch (error) { if (!controller.signal.aborted) setError(errorMessage(error)) }
    finally { if (!controller.signal.aborted) setLoading(false) }
  }
  return <section>
    <h2>Alerts</h2>
    <form className="product-form" onSubmit={event => { event.preventDefault(); void load() }}>
      <label>As of<input type="date" required value={asOf} onChange={event => setAsOf(event.target.value)} /></label>
      <label>Expiring through<input type="date" required min={asOf} value={through} onChange={event => setThrough(event.target.value)} /></label>
      
      <button disabled={loading}>Load alerts</button>
    </form>
    {error && <p role="alert">{error}</p>}
    {data && <div><p>Snapshot: {data.asOf}; expiration cutoff {data.through}.</p>
      <h3>Low stock</h3>{data.lowStockProducts.length === 0 ? <p>No low-stock products.</p> : <ul>{data.lowStockProducts.map(product => <li key={product.id}>{product.name}: {product.quantity} units</li>)}</ul>}
      <h3>Expiring products</h3>{data.expiringProducts.length === 0 ? <p>No expiring products.</p> : <ul>{data.expiringProducts.map(product => <li key={product.id}>{product.name}: {product.expirationDate}</li>)}</ul>}
      <h3>Overdue tasks</h3>{data.overdueTasks.length === 0 ? <p>No overdue tasks.</p> : <ul>{data.overdueTasks.map(task => <li key={task.id}>{task.title}: {task.dueDate} ({task.priority})</li>)}</ul>}
    </div>}
  </section>
}
