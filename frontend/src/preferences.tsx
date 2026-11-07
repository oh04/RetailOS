import { useEffect, useState } from 'react'
import type { ReactNode } from 'react'
import { apiJson, errorMessage } from './api'

import { defaults, PreferencesContext as Context } from './PreferencesContext'
import type { Preferences } from './PreferencesContext'
export function PreferencesProvider({ children }: { children: ReactNode }) {
  const [settings, setSettings] = useState(defaults)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  useEffect(() => {
    const controller = new AbortController()
    apiJson<Preferences>('/api/account/settings', { signal: controller.signal }).then(data => {
      if (!controller.signal.aborted) setSettings(data)
    }).catch(error => { if (!controller.signal.aborted) setError(errorMessage(error)) }).finally(() => { if (!controller.signal.aborted) setLoading(false) })
    return () => controller.abort()
  }, [])
  useEffect(() => {
    const media = window.matchMedia('(prefers-color-scheme: dark)')
    const apply = () => {
      document.documentElement.dataset.theme = settings.theme === 'DARK' || (settings.theme === 'SYSTEM' && media.matches) ? 'dark' : 'light'
      document.documentElement.style.fontSize = `${settings.textScale}%`
    }
    apply(); media.addEventListener('change', apply)
    return () => { media.removeEventListener('change', apply); delete document.documentElement.dataset.theme; document.documentElement.style.fontSize = '' }
  }, [settings.theme, settings.textScale])
  async function save(value: Preferences) {
    const saved = await apiJson<Preferences>('/api/account/settings', { method: 'PUT', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(value) })
    setSettings(saved); setError('')
  }
  return <Context.Provider value={{ settings, loading, error, save }}>{children}</Context.Provider>
}
