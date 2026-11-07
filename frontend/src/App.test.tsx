import { beforeEach, expect, it, vi } from 'vitest'
import { render, screen, act } from '@testing-library/react'
import App from './App'
import { apiFetch, SESSION_EXPIRED } from './api'
vi.mock('./api', async original => ({ ...await original<typeof import('./api')>(), apiFetch: vi.fn() }))
vi.mock('./WorkAccess', () => ({ default: () => <div>Private workspace</div> }))
const request = vi.mocked(apiFetch)
beforeEach(() => request.mockReset())

it('restores the account and closes private screens when the session expires', async () => {
  request.mockResolvedValue(new Response(JSON.stringify({ id: 1, email: 'manager@example.test', role: 'MANAGER' })))
  render(<App />)
  expect(await screen.findByText('Private workspace')).toBeInTheDocument()
  act(() => window.dispatchEvent(new Event(SESSION_EXPIRED)))
  expect(screen.queryByText('Private workspace')).not.toBeInTheDocument()
  expect(screen.getByRole('heading', { name: 'Sign in' })).toBeInTheDocument()
  expect(screen.getByRole('status')).toHaveTextContent('Your session expired.')
})

it('shows sign in for an anonymous session', async () => {
  request.mockResolvedValue(new Response(null, { status: 401 }))
  render(<App />)
  expect(await screen.findByRole('heading', { name: 'Sign in' })).toBeInTheDocument()
  expect(screen.queryByText('Private workspace')).not.toBeInTheDocument()
})
it('blocks the workspace until first-login setup is complete',async()=>{
 request.mockResolvedValue(new Response(JSON.stringify({id:1,email:'pending',role:'EMPLOYEE',setupRequired:true})))
 render(<App/>);expect(await screen.findByRole('heading',{name:'Finish your account'})).toBeInTheDocument();expect(screen.queryByText('Private workspace')).not.toBeInTheDocument()
})
