import { useEffect, useRef, useState } from 'react'
import type { Product, StockAdjustment } from './types'
import { usePreferences } from './PreferencesContext'
import { apiFetch, requireOk, errorMessage } from './api'

type Props = {
    product: Product
    onClose: () => void
}

function StockHistoryPanel({ product, onClose }: Props) {
    const [entries, setEntries] = useState<StockAdjustment[]>([])
    const [loading, setLoading] = useState(false)
    const [error, setError] = useState('')
    const [hasLoaded, setHasLoaded] = useState(false)
    const [page, setPage] = useState(0)
    const { settings } = usePreferences()
    const [pageSize, setPageSize] = useState(settings.pageSize)
    const request = useRef<AbortController | null>(null)
    useEffect(() => () => request.current?.abort(), [])

    async function loadHistory(requestedPage: number, limit = pageSize) {
        request.current?.abort()
        const controller = new AbortController()
        request.current = controller

        try {
            setLoading(true)
            setError('')
            const response = await apiFetch(`/api/products/${product.id}/adjustments?limit=${limit}&page=${requestedPage}`, { signal: controller.signal })
            await requireOk(response)
            const data: StockAdjustment[] = await response.json()
            if (controller.signal.aborted) return
            setEntries(data)
            setPage(requestedPage)
            setHasLoaded(true)
        } catch (error) {
            if (!controller.signal.aborted) setError(errorMessage(error))
        } finally {
            if (!controller.signal.aborted) setLoading(false)
        }

    }

    return (
        <section>
            <h2>Stock history: {product.name}</h2>
            <button type="button" onClick={onClose}>Close history</button>
            <button type="button" onClick={() => void loadHistory(0)} disabled={loading}>Load history</button>
            {error && <p role="alert">{error}</p>}
            {hasLoaded && !loading && !error && entries.length === 0 && (<p>{page === 0 ? 'No adjustments recorded.' : 'No more adjustments.'}</p>)}
            <div className="table-scroll"><table>
                <thead>
                    <tr>
                        <th>Change</th>
                        <th>Resulting quantity</th>
                        <th>Recorded at</th><th>Recorded by</th>
                    </tr>
                </thead>
                <tbody>
                    {entries.map((entry) => (
                        <tr key={entry.id}>
                            <td>{entry.change}</td>
                            <td>{entry.resultingQuantity}</td>
                            <td>{new Date(entry.createdAt).toLocaleString()}</td><td>{entry.actorEmail ?? 'Not recorded'}</td>
                        </tr>
                    ))}
                </tbody>
            </table></div>
            <button type="button" onClick={() => void loadHistory(page - 1)} disabled={loading || !hasLoaded || page === 0}>
                Previous
            </button>
            <button type="button" onClick={() => void loadHistory(page + 1)} disabled={loading || !hasLoaded || entries.length < pageSize}>
                Next
            </button>
            <label>History items per page<select value={pageSize} disabled={loading} onChange={event => { const size = Number(event.target.value); setPageSize(size); void loadHistory(0, size) }}>{[5,10,20,50,100].map(size => <option key={size}>{size}</option>)}</select></label>
            {hasLoaded && <p>Page {page + 1} — {pageSize} entries per page</p>}
        </section>
    )
}

export default StockHistoryPanel