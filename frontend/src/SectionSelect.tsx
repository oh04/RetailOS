import { useEffect, useState } from 'react'
import { apiJson, errorMessage } from './api'
type Section = { id: number; name: string }
export default function SectionSelect({ value, onChange, canCreate = false, filter = false, disabled = false, refreshVersion = 0, canDelete = false, onDeleted }: { value: string; onChange: (value: string) => void; canCreate?: boolean; canDelete?: boolean; filter?: boolean; disabled?: boolean; refreshVersion?: number; onDeleted?: (name: string) => void }) {
  const [sections, setSections] = useState<Section[]>([])
  const [adding, setAdding] = useState(false)
  const [name, setName] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  useEffect(() => {
    const controller = new AbortController()
    apiJson<Section[]>('/api/sections', { signal: controller.signal }).then(data => { if (!controller.signal.aborted) setSections(Array.isArray(data) ? data : []) }).catch(error => { if (!controller.signal.aborted) setError(errorMessage(error)) })
    return () => controller.abort()
  }, [refreshVersion])
  async function create() {
    if (!name.trim()) { setError('Enter a section name.'); return }
    setBusy(true); setError('')
    try {
      const section = await apiJson<Section>('/api/sections', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ name: name.trim() }) })
      setSections(current => [...current, section].sort((a,b) => a.name.localeCompare(b.name))); onChange(section.name); setName(''); setAdding(false)
    } catch (error) { setError(errorMessage(error)) }
    finally { setBusy(false) }
  }
  async function remove() {
    const section = sections.find(section => section.name === value)
    if (!section || !window.confirm(`Delete section "${section.name}"? Its products will move to Uncategorized.`)) return
    setBusy(true); setError('')
    try {
      await apiJson<void>(`/api/sections/${section.id}`, { method: 'DELETE' })
      setSections(current => current.filter(item => item.id !== section.id)); onChange(filter ? '' : 'Uncategorized'); onDeleted?.(section.name)
    } catch (error) { setError(errorMessage(error)) }
    finally { setBusy(false) }
  }
  return <div>
    <label>{filter ? 'Filter by section' : 'Section'}<select value={value} disabled={disabled || busy} onChange={event => onChange(event.target.value)}>
      <option value="">{filter ? 'All sections' : 'Uncategorized'}</option>
      {value && !sections.some(section => section.name === value) && <option value={value}>{value}</option>}
      {sections.map(section => <option key={section.id} value={section.name}>{section.name}</option>)}
    </select></label>
    {canCreate && <button type="button" disabled={disabled || busy} onClick={() => setAdding(!adding)}>{adding ? 'Cancel new section' : '+ New section'}</button>}
    {(canCreate || canDelete) && value && value.toLowerCase() !== 'uncategorized' && <button type="button" className="danger" disabled={disabled || busy} onClick={() => void remove()}>Delete section</button>}
    {adding && <div><label>New section name<input maxLength={80} value={name} onChange={event => setName(event.target.value)} disabled={busy} /></label><button type="button" onClick={() => void create()} disabled={busy}>Add section</button></div>}
    {error && <p role="alert">{error}</p>}
  </div>
}
