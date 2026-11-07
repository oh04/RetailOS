import { beforeEach, expect, it, vi } from 'vitest'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import TaskPanel from './TaskPanel'
import { apiJson } from './api'
import type { Task } from './types'

vi.mock('./api', async original => ({ ...await original<typeof import('./api')>(), apiJson: vi.fn() }))
const request = vi.mocked(apiJson)
const task: Task = { id: 9, title: 'Count shelves', status: 'TODO', priority: 'HIGH', assigneeId: 2, createdAt: '2026-10-30T12:00:00Z', dueDate: null }
const page = { items: [task], page: 0, size: 20, totalItems: 1, totalPages: 1 }
beforeEach(() => request.mockReset())

it('employees can complete assigned tasks without manager controls or account requests', async () => {
  request.mockImplementation(async url => String(url).endsWith('/status') ? { ...task, status: 'DONE' } : page)
  const changed = vi.fn()
  render(<TaskPanel canManage={false} onChanged={changed} />)
  const user = userEvent.setup()
  expect(screen.queryByRole('button', { name: 'Create task' })).not.toBeInTheDocument()
  await user.click(screen.getByRole('button', { name: 'Load tasks' }))
  await user.click(await screen.findByRole('button', { name: 'Complete' }))
  await waitFor(() => expect(changed).toHaveBeenCalledOnce())
  expect(request).toHaveBeenCalledWith('/api/tasks/9/status', expect.objectContaining({ method: 'PATCH', body: JSON.stringify({ status: 'DONE' }) }))
  expect(request.mock.calls.some(([url]) => String(url).startsWith('/api/users'))).toBe(false)
  expect(screen.queryByRole('button', { name: 'Delete task' })).not.toBeInTheDocument()
})

it('managers create tasks with priority and an employee assignment', async () => {
  request.mockImplementation(async url => String(url).startsWith('/api/users') ? { items: [{ id: 2, email: 'employee@example.test', role: 'EMPLOYEE' }], totalPages: 1 } : String(url) === '/api/tasks' ? task : page)
  render(<TaskPanel canManage onChanged={vi.fn()} />)
  const user = userEvent.setup()
  await user.type(screen.getByLabelText('Task title'), 'Count shelves')
  await waitFor(() => expect(screen.getByLabelText('Assign to employee')).toBeEnabled())
  await user.selectOptions(screen.getByLabelText('Priority'), 'HIGH')
  await user.selectOptions(screen.getByLabelText('Assign to employee'), '2')
  await user.click(screen.getByRole('button', { name: 'Create task' }))
  await waitFor(() => expect(request).toHaveBeenCalledWith('/api/tasks', expect.objectContaining({ method: 'POST', body: JSON.stringify({ title: 'Count shelves', dueDate: null, priority: 'HIGH', assigneeId: 2 }) })))
})

it('keeps task fields when a write fails', async () => {
  request.mockImplementation(async url => {
    if (String(url) === '/api/tasks') throw new Error('Task title rejected')
    return { items: [], totalPages: 0 }
  })
  render(<TaskPanel canManage onChanged={vi.fn()} />)
  const user = userEvent.setup()
  await user.type(screen.getByLabelText('Task title'), 'Keep this title')
  await user.click(screen.getByRole('button', { name: 'Create task' }))
  expect(await screen.findByRole('alert')).toHaveTextContent('Task title rejected')
  expect(screen.getByLabelText('Task title')).toHaveValue('Keep this title')
})
