import { expect, it, vi } from 'vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import AuthPanel from './AuthPanel'
import { apiFetch } from './api'
vi.mock('./api',async original => ({...await original<typeof import('./api')>(),apiFetch:vi.fn()}))
it('activates with a boss-issued ID and code before first-login setup',async()=>{
 vi.mocked(apiFetch).mockResolvedValue(new Response(null,{status:204}))
 render(<AuthPanel onAuthenticated={vi.fn()}/>);const user=userEvent.setup()
 await user.click(screen.getByRole('button',{name:'New account / activate'}))
 await user.type(screen.getByLabelText('Employee ID'),'0000001')
 await user.type(screen.getByLabelText('Activation code'),'OneTimeCode')
 await user.type(screen.getByLabelText('Password'),'FictionalPass123!')
 await user.click(screen.getByRole('button',{name:'Activate account'}))
 expect(await screen.findByRole('status')).toHaveTextContent('Account activated')
 expect(apiFetch).toHaveBeenCalledWith('/api/auth/activate',expect.objectContaining({body:JSON.stringify({employeeId:'0000001',activationCode:'OneTimeCode',password:'FictionalPass123!'})}))
})
it('toggles password visibility without submitting and hides it when changing modes',async () => {
  render(<AuthPanel onAuthenticated={vi.fn()} />)
  const user=userEvent.setup()
  const password=screen.getByLabelText('Password')
  await user.type(password,'ExamplePassword123!')
  expect(password).toHaveAttribute('type','password')
  await user.click(screen.getByRole('button',{name:'Show password'}))
  expect(password).toHaveAttribute('type','text')
  expect(password).toHaveValue('ExamplePassword123!')
  await user.click(screen.getByRole('button',{name:'Hide password'}))
  expect(password).toHaveAttribute('type','password')
  await user.click(screen.getByRole('button',{name:'Show password'}))
  await user.click(screen.getByRole('button',{name:'New account / activate'}))
  expect(screen.getByLabelText('Password')).toHaveAttribute('type','password')
})
it('identifies a server problem instead of blaming the password',async () => {
  vi.mocked(apiFetch).mockResolvedValue(new Response('{}',{status:500}))
  render(<AuthPanel onAuthenticated={vi.fn()} />)
  const user=userEvent.setup()
  await user.type(screen.getByLabelText('Employee ID'),'boss.qa@example.test')
  await user.type(screen.getByLabelText('Password'),'RetailOS-Test!2026')
  await user.click(screen.getByRole('button',{name:'Sign in'}))
  expect(await screen.findByRole('alert')).toHaveTextContent('The server could not sign you in')
})
