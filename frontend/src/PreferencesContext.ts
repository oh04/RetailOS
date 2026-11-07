import { createContext, useContext } from 'react'
export type Preferences = { email: string; displayName: string; phone: string; birthday?: string | null; theme: 'LIGHT' | 'DARK' | 'SYSTEM'; textScale: number; pageSize: number }
export const defaults: Preferences = { email: '', displayName: '', phone: '', theme: 'SYSTEM', textScale: 100, pageSize: 20 }
export const PreferencesContext = createContext({ settings: defaults, loading: false, error: '', save: async (value: Preferences): Promise<void> => { throw new Error(`Sign in to save settings for ${value.email}`) } })
export function usePreferences() { return useContext(PreferencesContext) }
