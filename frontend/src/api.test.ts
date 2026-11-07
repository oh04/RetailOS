import { afterEach, describe, expect, it, vi } from 'vitest'
import { apiFetch, apiJson, requireOk, SESSION_EXPIRED, sessionChanged } from './api'

const json = (value: unknown, status = 200) => new Response(JSON.stringify(value), { status, headers: { 'Content-Type': 'application/json' } })
afterEach(() => vi.unstubAllGlobals())

describe('API requests', () => {
  it('refreshes CSRF for each write and preserves JSON headers', async () => {
    const fetch = vi.fn().mockResolvedValueOnce(json({ token: 'first', headerName: 'X-CSRF-TOKEN' })).mockResolvedValueOnce(new Response(null, { status: 204 })).mockResolvedValueOnce(json({ token: 'second', headerName: 'X-CSRF-TOKEN' })).mockResolvedValueOnce(new Response(null, { status: 204 }))
    vi.stubGlobal('fetch', fetch)
    await apiJson<void>('/api/tasks/1', { method: 'DELETE' })
    await apiFetch('/api/tasks/2/status', { method: 'PATCH', headers: { 'Content-Type': 'application/json' }, body: '{"status":"DONE"}' })
    expect(fetch.mock.calls[1][1].headers.get('X-CSRF-TOKEN')).toBe('first')
    expect(fetch.mock.calls[3][1].headers.get('X-CSRF-TOKEN')).toBe('second')
    expect(fetch.mock.calls[3][1].headers.get('Content-Type')).toBe('application/json')
    expect(fetch.mock.calls[3][1].credentials).toBe('same-origin')
  })
  it('shows field errors from the backend', async () => {
    await expect(requireOk(json({ errors: { title: 'must not be blank' } }, 400))).rejects.toThrow('title: must not be blank')
  })
  it('expires a protected session but leaves failed login on the login form', async () => {
    vi.stubGlobal('fetch', vi.fn().mockImplementation(() => Promise.resolve(json({}, 401))))
    const expired = vi.fn()
    window.addEventListener(SESSION_EXPIRED, expired)
    await apiFetch('/api/auth/me')
    expect(expired).not.toHaveBeenCalled()
    await apiFetch('/api/tasks')
    expect(expired).toHaveBeenCalledOnce()
    window.removeEventListener(SESSION_EXPIRED, expired)
  })
  it('ignores a late unauthorized response from an older session', async () => {
    let resolve!: (value: Response) => void
    vi.stubGlobal('fetch', vi.fn(() => new Promise<Response>(done => { resolve = done })))
    const expired = vi.fn()
    window.addEventListener(SESSION_EXPIRED, expired)
    const pending = apiFetch('/api/products')
    sessionChanged()
    resolve(json({}, 401))
    await pending
    expect(expired).not.toHaveBeenCalled()
    window.removeEventListener(SESSION_EXPIRED, expired)
  })
})
