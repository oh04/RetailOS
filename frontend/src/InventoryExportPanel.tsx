import DownloadLink from './DownloadLink'
import { useState } from 'react'
import { queryString } from './usePagedResource'

export default function InventoryExportPanel() {
  const [category, setCategory] = useState('')
  const [through, setThrough] = useState('')
  const [threshold, setThreshold] = useState('')
  const validThreshold = threshold === '' || (Number.isInteger(Number(threshold)) && Number(threshold) >= 0 && Number(threshold) <= 2147483647)
  const query = queryString({ category: category.trim(), through, threshold })
  return <section><h2>Inventory CSV export</h2>
    
    <label>Export section<input value={category} onChange={event => setCategory(event.target.value)} /></label>
    <label>Export expiration cutoff<input type="date" value={through} onChange={event => setThrough(event.target.value)} /></label>
    <label>Export maximum quantity<input type="number" min="0" max="2147483647" step="1" value={threshold} onChange={event => setThreshold(event.target.value)} /></label>
    {validThreshold ? <footer className="section-downloads"><span>Export results</span><DownloadLink href={`/api/products/export${query ? `?${query}` : ''}`} label="Download filtered inventory CSV"/></footer> : <p role="alert">Maximum quantity must be a whole number from 0 to 2147483647.</p>}
  </section>
}
