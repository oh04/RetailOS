import { beforeEach, expect, it, vi } from 'vitest'
import { render, screen, waitFor, fireEvent } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import SettingsPanel from './SettingsPanel'
import { PreferencesProvider } from './preferences'
import { apiJson } from './api'
vi.mock('./api', async original => ({ ...await original<typeof import('./api')>(), apiJson: vi.fn() }))
const request=vi.mocked(apiJson)
const settings={ birthday:'1995-06-15', email:'person@example.test', displayName:'Omar', phone:'555-010-1234', theme:'LIGHT', textScale:100, pageSize:20 }
beforeEach(() => request.mockReset())
it('restores account preferences and saves dark mode and larger text', async () => {
  request.mockImplementation(async (_url, options) => options?.method==='PUT' ? { ...settings, ...JSON.parse(String(options.body)) } : settings)
  render(<PreferencesProvider><SettingsPanel canManage={false} onDemo={vi.fn()} /></PreferencesProvider>)
  await waitFor(() => expect(screen.getByLabelText('Your name')).toHaveValue('Omar'))
  expect(screen.getByLabelText('Phone number')).toBeRequired()
  const user=userEvent.setup()
  await user.selectOptions(screen.getByLabelText('Appearance'),'DARK')
  fireEvent.change(screen.getByRole('slider'), { target: { value: '130' } })
  await user.selectOptions(screen.getByLabelText('Default items per page'),'50')
  await user.click(screen.getByRole('button',{name:'Save settings'}))
  expect(await screen.findByRole('status')).toHaveTextContent('saved to your account')
  expect(document.documentElement.dataset.theme).toBe('dark')
  expect(document.documentElement.style.fontSize).toBe('130%')
  expect(request).toHaveBeenCalledWith('/api/account/settings',expect.objectContaining({method:'PUT',body:expect.stringContaining('"pageSize":50')}))
  expect(screen.queryByRole('button',{name:'Add demo data'})).not.toBeInTheDocument()
})
it('keeps the draft when saving fails', async () => {
  request.mockImplementation(async (_url, options) => { if(options?.method==='PUT') throw new Error('Save failed'); return settings })
  render(<PreferencesProvider><SettingsPanel canManage={false} onDemo={vi.fn()} /></PreferencesProvider>)
  await waitFor(() => expect(screen.getByLabelText('Your name')).toHaveValue('Omar'))
  const user=userEvent.setup()
  await user.type(screen.getByLabelText('Your name'),' Hasan')
  await user.click(screen.getByRole('button',{name:'Save settings'}))
  expect(await screen.findByRole('alert')).toHaveTextContent('Save failed')
  expect(screen.getByLabelText('Your name')).toHaveValue('Omar Hasan')
})
