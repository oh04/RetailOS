import { useState } from 'react'
import type { AuditEvent } from './types'
import { usePagedResource } from './usePagedResource'
import Pagination from './Pagination'

export default function AuditPanel() {
  const events = usePagedResource<AuditEvent>('/api/audit/events')
  const [entityType, setEntityType] = useState('')
  const [entityId, setEntityId] = useState('')
  const [action, setAction] = useState('')
  const [actorId, setActorId] = useState('')
  const [from, setFrom] = useState('')
  const [through, setThrough] = useState('')
  const [error, setError] = useState('')
  return <section><h2>Audit history</h2>
    <form className="product-form" onSubmit={event => {
      event.preventDefault(); setError('')
      if (from && through && new Date(from) > new Date(through)) { setError('End time must follow start time.'); return }
      void events.load(0, { entityType, entityId, action: action.trim(), actorId, from: from ? new Date(from).toISOString() : '', through: through ? new Date(through).toISOString() : '' })
    }}>
      <label>Entity<select value={entityType} onChange={event => setEntityType(event.target.value)}><option value="">All</option><option>PRODUCT</option><option>TASK</option><option>USER</option></select></label>
      <label>Entity ID<input type="number" min="1" value={entityId} onChange={event => setEntityId(event.target.value)} /></label>
      <label>Action<input value={action} onChange={event => setAction(event.target.value)} placeholder="STOCK_ADJUSTED" /></label>
      <label>Actor ID<input type="number" min="1" value={actorId} onChange={event => setActorId(event.target.value)} /></label>
      <label>From<input type="datetime-local" value={from} onChange={event => setFrom(event.target.value)} /></label>
      <label>Through<input type="datetime-local" value={through} onChange={event => setThrough(event.target.value)} /></label>
      <button disabled={events.loading}>Load audit history</button>
    </form>
    {(error || events.error) && <p role="alert">{error || events.error}</p>}

    {events.data?.totalItems === 0 && <p>No events match.</p>}
    <div className="table-scroll"><table><thead><tr><th>ID</th><th>Actor</th><th>Action</th><th>Entity</th><th>Details</th><th>Recorded at</th></tr></thead><tbody>{events.data?.items.map(event => <tr key={event.id}><td>{event.id}</td><td>{event.actorEmail ?? 'System'}</td><td>{event.action}</td><td>{event.entityType} #{event.entityId}</td><td>{event.details}</td><td>{new Date(event.createdAt).toLocaleString()}</td></tr>)}</tbody></table></div>
    <Pagination pageSize={events.pageSize} onSizeChange={events.setPageSize} data={events.data} disabled={events.loading} onPage={page => void events.load(page)} />
  </section>
}
