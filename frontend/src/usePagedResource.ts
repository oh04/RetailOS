import { useCallback, useEffect, useRef, useState } from 'react'
import { usePreferences } from './PreferencesContext'
import { apiJson, errorMessage } from './api'
import type { PageResponse } from './types'

export type Filters = Record<string, string>
export function queryString(filters: Filters): string {
  const query = new URLSearchParams()
  for (const [key, value] of Object.entries(filters)) if (value !== '') query.set(key, value)
  return query.toString()
}

export function usePagedResource<T>(url: string, initialSize?: number) {
  const { settings } = usePreferences()
  const [chosenSize, setChosenSize] = useState<number | null>(null)
  const size = chosenSize ?? initialSize ?? settings.pageSize
  const [data, setData] = useState<PageResponse<T> | null>(null)
  const [loading, setLoading] = useState(false)
  const [error, setError] = useState('')
  const [appliedFilters, setAppliedFilters] = useState<Filters>({})
  const filtersRef = useRef<Filters>({})
  const controller = useRef<AbortController | null>(null)
  const pageRef = useRef(0)
  useEffect(() => () => controller.current?.abort(), [])

  const load = useCallback(async (page = 0, filters?: Filters, requestedSize = size) => {
    controller.current?.abort()
    const request = new AbortController()
    controller.current = request
    const selected = { ...(filters ?? filtersRef.current) }
    setLoading(true)
    setError('')
    try {
      const fetchPage = (number: number) => apiJson<PageResponse<T>>(
        `${url}?${queryString({ ...selected, page: String(number), size: String(requestedSize) })}`,
        { signal: request.signal },
      )
      let result = await fetchPage(page)
      // Deleting the last item on a page can reduce the number of available pages.
      if (result.items.length === 0 && page > 0 && page >= result.totalPages) {
        result = await fetchPage(Math.max(0, result.totalPages - 1))
      }
      if (!request.signal.aborted) {
        filtersRef.current = selected
        pageRef.current = result.page
        setAppliedFilters(selected)
        setData(result)
      }
    } catch (error) {
      if (!request.signal.aborted) setError(errorMessage(error))
    } finally {
      if (!request.signal.aborted) setLoading(false)
    }
  }, [url, size])

  useEffect(() => {
    if (data && data.size !== size) {
      // Apply a newly restored or saved account page-size preference to loaded lists.
      // eslint-disable-next-line react-hooks/set-state-in-effect
      void load(0)
    }
  }, [data, size, load])

  const refresh = useCallback(() => load(pageRef.current), [load])
  function setPageSize(value: number) { setChosenSize(value); void load(0, undefined, value) }
  return { data, loading, error, appliedFilters, load, refresh, pageSize: size, setPageSize }
}
