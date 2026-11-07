type CsrfResponse = { token: string; headerName: string }
type Problem = { detail?: string; title?: string; code?: string; errors?: Record<string, string> }
export const SESSION_EXPIRED = 'retailos:session-expired'
let sessionVersion = 0
export function sessionChanged() { sessionVersion += 1 }

export class ApiError extends Error {
  status: number
  constructor(status: number, message: string) {
    super(message)
    this.name = 'ApiError'
    this.status = status
  }
}

export async function requireOk(response: Response): Promise<void> {
  if (response.ok) return
  const problem: Problem | null = await response.json().catch(() => null)
  const fields = problem?.errors ? Object.entries(problem.errors).map(([field, message]) => `${field}: ${message}`).join('; ') : ''
  const detail = fields || problem?.detail || problem?.title || `Request failed (${response.status})`
  throw new ApiError(response.status, detail)
}

export function errorMessage(error: unknown): string {
  if (error instanceof TypeError) return 'Could not connect to RetailOS. Check the backend.'
  return error instanceof Error ? error.message : 'The request failed. Please retry.'
}

export async function apiFetch(url: string, options: RequestInit = {}): Promise<Response> {
  const version = sessionVersion
  const method = (options.method ?? 'GET').toUpperCase()
  const headers = new Headers(options.headers)
  if (!['GET', 'HEAD', 'OPTIONS'].includes(method)) {
    const tokenResponse = await fetch('/api/auth/csrf', {
      credentials: 'same-origin', cache: 'no-store', signal: options.signal,
    })
    await requireOk(tokenResponse)
    const csrf: CsrfResponse = await tokenResponse.json()
    headers.set(csrf.headerName, csrf.token)
  }
  const response = await fetch(url, { ...options, headers, credentials: 'same-origin' })
  if (response.status === 401 && !url.startsWith('/api/auth/') && !options.signal?.aborted && version === sessionVersion) {
    sessionChanged()
    window.dispatchEvent(new Event(SESSION_EXPIRED))
  }
  if(response.status===403&&!options.signal?.aborted){const problem=await response.clone().json().catch(()=>null);if(problem?.code==='CLOCK_REQUIRED')window.dispatchEvent(new Event('retailos:work-access-changed'))}
  if(response.ok&&method==='POST'&&/^\/api\/workforce\/clock-(in|out)/.test(url))window.dispatchEvent(new Event('retailos:work-access-changed'))
  return response
}

export async function apiJson<T>(url: string, options: RequestInit = {}): Promise<T> {
  const response = await apiFetch(url, options)
  await requireOk(response)
  return response.status === 204 ? undefined as T : response.json() as Promise<T>
}
