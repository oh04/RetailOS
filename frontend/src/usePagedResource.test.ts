import { act, renderHook } from '@testing-library/react'
import { beforeEach, expect, it, vi } from 'vitest'
import { apiJson } from './api'
import { usePagedResource } from './usePagedResource'
vi.mock('./api', async original => ({ ...await original<typeof import('./api')>(), apiJson: vi.fn() }))
const request = vi.mocked(apiJson)
beforeEach(() => request.mockReset())

it('preserves applied filters across pages', async () => {
  request.mockResolvedValue({ items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 })
  const { result } = renderHook(() => usePagedResource('/api/products/page'))
  await act(() => result.current.load(0, { q: 'milk & bread', category: 'Food' }))
  await act(() => result.current.load(1))
  const url = new URL(String(request.mock.calls[1][0]), 'http://localhost')
  expect(url.searchParams.get('q')).toBe('milk & bread')
  expect(url.searchParams.get('category')).toBe('Food')
  expect(url.searchParams.get('page')).toBe('1')
})

it('returns to the last remaining page after deletion', async () => {
  request.mockResolvedValueOnce({ items: [], page: 2, size: 20, totalItems: 21, totalPages: 2 }).mockResolvedValueOnce({ items: ['last'], page: 1, size: 20, totalItems: 21, totalPages: 2 })
  const { result } = renderHook(() => usePagedResource<string>('/api/tasks/page'))
  await act(() => result.current.load(2))
  expect(String(request.mock.calls[1][0])).toContain('page=1')
  expect(result.current.data?.items).toEqual(['last'])
})

it('discards stale results when filters change', async () => {
  let resolve!: (value: unknown) => void
  request.mockImplementationOnce(() => new Promise(done => { resolve = done })).mockResolvedValueOnce({ items: ['new'], page: 0, totalItems: 1, totalPages: 1, size: 20 })
  const { result } = renderHook(() => usePagedResource<string>('/api/tasks/page'))
  let old!: Promise<void>
  act(() => { old = result.current.load(0, { status: 'TODO' }) })
  await act(() => result.current.load(0, { status: 'DONE' }))
  await act(async () => { resolve({ items: ['old'], page: 0 }); await old })
  expect(result.current.data?.items).toEqual(['new'])
})

it('returns to page zero when deleting the final matching item', async () => {
  request.mockResolvedValueOnce({ items: [], page: 1, size: 20, totalItems: 0, totalPages: 0 }).mockResolvedValueOnce({ items: [], page: 0, size: 20, totalItems: 0, totalPages: 0 })
  const { result } = renderHook(() => usePagedResource('/api/tasks/page'))
  await act(() => result.current.load(1))
  expect(result.current.data?.page).toBe(0)
})

it('changes page size and resets to the first page', async () => {
  request.mockResolvedValue({items:[],page:0,size:50,totalItems:0,totalPages:0})
  const {result}=renderHook(() => usePagedResource('/api/products/page'))
  await act(async () => { result.current.setPageSize(50) })
  expect(String(request.mock.calls[0][0])).toContain('page=0&size=50')
  expect(result.current.pageSize).toBe(50)
})
