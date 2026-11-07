import { expect, it, vi } from 'vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import SummaryPanel from './SummaryPanel'
import { apiJson } from './api'
vi.mock('./api', async original => ({ ...await original<typeof import('./api')>(), apiJson: vi.fn() }))
it('takes summary labels to their corresponding filtered view', async () => {
  vi.mocked(apiJson).mockImplementation(async url => String(url)==='/api/backroom/summary' ? { floorUnits:20, backroomUnits:80, lowStockCount:2, priorityCount:1 } : { asOf:'2026-10-30', inventory:{productCount:3,totalUnits:20,lowStockCount:0}, tasks:{totalTasks:5,todoTasks:2,inProgressTasks:1,completedTasks:2,overdueTasks:1} })
  const navigate=vi.fn()
  render(<SummaryPanel refreshVersion={0} onNavigate={navigate} />)
  const user=userEvent.setup()
  await user.click(await screen.findByRole('button',{name:'Priority pulls'}))
  expect(navigate).toHaveBeenLastCalledWith('priorities')
  await user.click(screen.getByRole('button',{name:'To do'}))
  expect(navigate).toHaveBeenLastCalledWith('TODO')
  await user.click(screen.getByRole('button',{name:'Low stock'}))
  expect(navigate).toHaveBeenLastCalledWith('lowStock')
  expect(screen.getByText('100')).toBeInTheDocument()
})
