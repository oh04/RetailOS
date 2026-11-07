import { expect, it, vi } from 'vitest'
import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import SectionSelect from './SectionSelect'
import { apiJson } from './api'
vi.mock('./api', async original => ({ ...await original<typeof import('./api')>(), apiJson: vi.fn() }))
it('creates a section and selects it without submitting the product', async () => {
  vi.mocked(apiJson).mockImplementation(async (_url,options) => options?.method==='POST' ? {id:2,name:'Frozen'} : [{id:1,name:'Dairy'}])
  const change=vi.fn()
  render(<SectionSelect value="" onChange={change} canCreate />)
  const user=userEvent.setup()
  await waitFor(() => expect(screen.getByRole('option',{name:'Dairy'})).toBeInTheDocument())
  await user.click(screen.getByRole('button',{name:'+ New section'}))
  await user.type(screen.getByLabelText('New section name'),'Frozen')
  await user.click(screen.getByRole('button',{name:'Add section'}))
  await waitFor(() => expect(change).toHaveBeenCalledWith('Frozen'))
  expect(apiJson).toHaveBeenCalledWith('/api/sections',expect.objectContaining({method:'POST'}))
})

it('confirms section deletion and resets the selected filter', async () => {
  vi.spyOn(window,'confirm').mockReturnValue(true)
  vi.mocked(apiJson).mockImplementation(async (_url,options) => options?.method==='DELETE' ? undefined : [{id:1,name:'Dairy'}])
  const change=vi.fn(), deleted=vi.fn()
  render(<SectionSelect value="Dairy" onChange={change} onDeleted={deleted} filter canDelete />)
  await waitFor(() => expect(screen.getAllByRole('option',{name:'Dairy'})).toHaveLength(1))
  await userEvent.setup().click(screen.getByRole('button',{name:'Delete section'}))
  await waitFor(() => expect(apiJson).toHaveBeenCalledWith('/api/sections/1',{method:'DELETE'}))
  expect(deleted).toHaveBeenCalledWith('Dairy')
  expect(change).toHaveBeenCalledWith('')
})
