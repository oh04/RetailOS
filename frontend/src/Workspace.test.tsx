import { beforeEach, expect, it, vi } from 'vitest'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import Workspace from './Workspace'
import { apiJson } from './api'

vi.mock('./api', async original => ({ ...await original<typeof import('./api')>(), apiJson: vi.fn() }))
vi.mock('./WorkforcePanel', () => ({ default: () => null }))
vi.mock('./BackroomPanel', () => ({ default: () => null }))
vi.mock('./SummaryPanel', () => ({ default: () => null }))
vi.mock('./TaskPanel', () => ({ default: () => null }))
vi.mock('./AlertsPanel', () => ({ default: () => null }))
vi.mock('./ExpirationReport', () => ({ default: () => null }))
vi.mock('./OverdueReport', () => ({ default: () => null }))
const request = vi.mocked(apiJson)
const product = { id: 7, name: 'Milk', quantity: 12, category: 'Food', expirationDate: null }
beforeEach(() => { request.mockReset(); request.mockResolvedValue({ items: [product], page: 0, size: 20, totalItems: 1, totalPages: 1 }) })

it('hides inventory writes and management panels from employees', async () => {
  render(<Workspace user={{ id: 2, email: 'employee@example.test', role: 'EMPLOYEE' }} />)
  await userEvent.setup().click(screen.getByRole('button', { name: 'Inventory' }))
  await userEvent.setup().click(screen.getByRole('button', { name: 'Load inventory' }))
  expect(await screen.findByText('Milk')).toBeInTheDocument()
  expect(screen.getByRole('button', { name: 'Milk' })).toBeInTheDocument()
  expect(screen.queryByRole('button', { name: 'History' })).not.toBeInTheDocument()
  for (const name of ['Create product', 'Receive', 'Sell', 'Edit', 'Delete']) expect(screen.queryByRole('button', { name })).not.toBeInTheDocument()
  expect(screen.queryByRole('heading', { name: 'Accounts' })).not.toBeInTheDocument()
  expect(screen.queryByRole('heading', { name: 'Audit history' })).not.toBeInTheDocument()
})

it('sends a signed stock adjustment and refreshes inventory', async () => {
  request.mockImplementation(async url => String(url).endsWith('/adjustments') ? product : { items: [product], page: 0, size: 20, totalItems: 1, totalPages: 1 })
  render(<Workspace user={{ id: 1, email: 'manager@example.test', role: 'MANAGER' }} />)
  const user = userEvent.setup()
  await user.click(screen.getByRole('button', { name: 'Inventory' }))
  await user.click(screen.getByRole('button', { name: 'Load inventory' }))
  const amount = screen.getByLabelText('Units to receive or sell')
  await user.clear(amount); await user.type(amount, '3')
  await user.click(await screen.findByRole('button', { name: 'Sell' }))
  await waitFor(() => expect(request).toHaveBeenCalledWith('/api/products/7/adjustments', expect.objectContaining({ method: 'POST', body: '{"change":-3}' })))
  expect(await screen.findByRole('status')).toHaveTextContent('Stock updated successfully.')
})

it('does not delete when confirmation is cancelled', async () => {
  vi.spyOn(window, 'confirm').mockReturnValue(false)
  render(<Workspace user={{ id: 1, email: 'manager@example.test', role: 'MANAGER' }} />)
  const user = userEvent.setup()
  await user.click(screen.getByRole('button', { name: 'Inventory' }))
  await user.click(screen.getByRole('button', { name: 'Load inventory' }))
  request.mockImplementation(async url=>String(url).endsWith('/details')?{product,trackingSince:'2026-11-02T00:00:00Z',lastSoldAt:null}:String(url)==='/api/sections'?[{name:'Food'}]:String(url).endsWith('/batches')?[]:{items:[product],page:0,size:20,totalItems:1,totalPages:1})
  await user.click(await screen.findByRole('button', { name: 'Milk' }))
  await user.click(await screen.findByRole('button', { name: 'Delete product' }))
  expect(request.mock.calls.some(([, options]) => options?.method === 'DELETE')).toBe(false)
})

it('switches views without losing inventory filters', async () => {
  render(<Workspace user={{ id: 1, email: 'manager@example.test', role: 'MANAGER' }} />)
  const user = userEvent.setup()
  await user.click(screen.getByRole('button',{name:'Search products'}))
  await user.type(screen.getByLabelText('Search products'), 'Milk')
  await user.click(screen.getByRole('button',{name:'Search'}))
  await user.click(screen.getByRole('button', { name: 'Reports' }))
  expect(screen.getByRole('button', { name: 'Reports' })).toHaveAttribute('aria-current', 'page')
  expect(screen.queryByRole('heading', { name: 'Inventory' })).not.toBeInTheDocument()
  await user.click(screen.getByRole('button', { name: 'Inventory' }))
  expect(screen.getByLabelText('Filter product name')).toHaveValue('Milk')
  expect(screen.getByRole('heading', { name: 'Inventory' })).toBeInTheDocument()
})

it('keeps CSV downloads below the inventory table',async()=>{
 render(<Workspace user={{id:1,email:'manager@example.test',role:'MANAGER'}}/>)
 await userEvent.setup().click(screen.getByRole('button',{name:'Inventory'}))
 const link=screen.getByRole('link',{name:'Download all inventory CSV'})
 expect(link).toHaveAttribute('href','/api/products/export')
 expect(screen.getByRole('table').compareDocumentPosition(link)&Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
})
it('employees do not receive management shortcuts or the rules page',async()=>{
 render(<Workspace user={{id:2,email:'employee@example.test',role:'EMPLOYEE'}}/>);const user=userEvent.setup()
 await user.click(screen.getByRole('button',{name:'Settings'}))
 expect(screen.queryByRole('button',{name:'Rules & reference'})).not.toBeInTheDocument()
 await user.hover(screen.getByRole('button',{name:'Team'}))
 expect(screen.queryByRole('button',{name:'Attendance'})).not.toBeInTheDocument()
 expect(screen.queryByRole('button',{name:'People'})).not.toBeInTheDocument()
})
it('opens search from Home and applies filters on the results page',async()=>{
 render(<Workspace user={{id:2,email:'employee@example.test',role:'EMPLOYEE'}}/>);const user=userEvent.setup()
 expect(screen.getByRole('button',{name:'Home'})).toHaveAttribute('aria-current','page')
 expect(screen.getByLabelText('Filter product name')).not.toBeVisible()
 await user.click(screen.getByRole('button',{name:'Search products'}))
 await user.type(screen.getByLabelText('Search products'),'Milk')
 await user.click(screen.getByRole('button',{name:'Search'}))
 await waitFor(()=>expect(request).toHaveBeenCalledWith(expect.stringContaining('q=Milk'),expect.anything()))
 expect(screen.getByLabelText('Filter product name')).toHaveValue('Milk')
 expect(screen.getByRole('button',{name:'Milk'})).toBeInTheDocument()
})
