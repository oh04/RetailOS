import { formatPhone, phonePattern } from './phone'
import { useState } from 'react'
import { usePreferences } from './PreferencesContext'
import type { Preferences } from './PreferencesContext'
import { apiJson, errorMessage, SESSION_EXPIRED, sessionChanged } from './api'

export default function SettingsPanel({ canManage, onDemo }: { canManage: boolean; onDemo: () => void }) {
  const { settings, loading, error, save } = usePreferences()
  const [latestBirthday]=useState(()=>new Date(Date.now()-86400000).toISOString().slice(0,10))
  const [draft, setDraft] = useState<Preferences | null>(null)
  const [busy, setBusy] = useState(false)
  const [message, setMessage] = useState('')
  const [failure, setFailure] = useState('')
  const value = draft ?? settings
  function change(patch: Partial<Preferences>) { setDraft({ ...value, ...patch }); setMessage('') }
  async function submit() {
    setBusy(true); setFailure(''); setMessage('')
    try { await save(value); setDraft(null); setMessage('Your settings are saved to your account.') }
    catch (error) { setFailure(errorMessage(error)) }
    finally { setBusy(false) }
  }
  async function demo() {
    setBusy(true); setFailure(''); setMessage('')
    try { const result = await apiJson<{ message: string }>('/api/demo/seed', { method: 'POST' }); setMessage(result.message); onDemo() }
    catch (error) { setFailure(errorMessage(error)) }
    finally { setBusy(false) }
  }
  return <section><h2>Your settings</h2>
    {(error || failure) && <p role="alert">{failure || error}</p>}
    {message && <p role="status">{message}</p>}
    <form className="product-form" onSubmit={event => { event.preventDefault(); void submit() }}>
      <label>Email<input value={value.email} readOnly /></label>
      <label>Your name<input value={value.displayName} maxLength={100} onChange={event => change({ displayName: event.target.value })} /></label>
      <label>Phone number<input required type="tel" value={formatPhone(value.phone)} maxLength={14} pattern={phonePattern} placeholder="(555)-123-4567" title="Enter a 10-digit phone number" autoComplete="tel" onChange={event => change({ phone: formatPhone(event.target.value) })} /></label>
      <label>Birthday<input type="date" required min="1900-01-01" max={latestBirthday} value={value.birthday??''} onChange={event=>change({birthday:event.target.value})}/></label>
      <label>Appearance<select value={value.theme} onChange={event => change({ theme: event.target.value as Preferences['theme'] })}><option value="SYSTEM">Follow device</option><option value="LIGHT">Light</option><option value="DARK">Dark</option></select></label>
      <label>Text size: {value.textScale}%<input type="range" min="80" max="150" step="10" value={value.textScale} onChange={event => change({ textScale: Number(event.target.value) })} /></label>
      <label>Default items per page<select value={value.pageSize} onChange={event => change({ pageSize: Number(event.target.value) })}>{[5,10,20,50,100].map(size => <option key={size}>{size}</option>)}</select></label>
      <button disabled={busy || loading}>Save settings</button>
    </form>
    <button disabled={busy} onClick={()=>{if(window.confirm('Sign out of all devices, including this one?')){setBusy(true);void apiJson('/api/auth/logout-all',{method:'POST'}).then(()=>{sessionChanged();window.dispatchEvent(new Event(SESSION_EXPIRED))}).catch(e=>setFailure(errorMessage(e))).finally(()=>setBusy(false))}}}>Sign out of all devices</button>
    {canManage && <details><summary>Demo store data</summary><p>Fictional sample data.</p><button type="button" onClick={() => void demo()} disabled={busy}>Add demo data</button></details>}
  </section>
}
