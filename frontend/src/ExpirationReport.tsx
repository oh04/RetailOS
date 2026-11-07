import DownloadLink from './DownloadLink'
import { useState } from 'react'
import { apiJson,errorMessage } from './api'
import { BatchDate } from './BatchPanel'
import type { Batch } from './BatchPanel'
import { today,daysAfter } from './dates'
export default function ExpirationReport({canManage=false,onChanged=()=>{}}:{canManage?:boolean;onChanged?:()=>void}) {
  const [range,setRange]=useState('7'),[through,setThrough]=useState('')
  const [items,setItems]=useState<Batch[]>([]),[loaded,setLoaded]=useState(false),[busy,setBusy]=useState(false),[error,setError]=useState('')
  async function load(cutoff=range==='all'?'9999-12-31':daysAfter(today(),Number(range))){setBusy(true);setError('');try{setItems(await apiJson<Batch[]>(`/api/inventory/expiration-batches?through=${cutoff}`));setThrough(cutoff);setLoaded(true)}catch(error){setError(errorMessage(error))}finally{setBusy(false)}}
  return <section><h2>Expiration report</h2><form className="product-form" onSubmit={event=>{event.preventDefault();void load()}}><label>Show batches<select value={range} onChange={event=>setRange(event.target.value)}><option value="0">Expired or expiring today</option><option value="7">Through the next 7 days</option><option value="30">Through the next 30 days</option><option value="all">All dated stock</option></select></label><button disabled={busy}>Load expiration report</button></form>
    {error&&<p role="alert">{error}</p>}{loaded&&<>{items.length===0&&<p>No batches match.</p>}</>}
    <div className="table-scroll"><table><thead><tr><th>Product / batch</th><th>Section</th><th>On floor</th><th>In backroom</th><th>Expires</th></tr></thead><tbody>{items.map(batch=><tr key={batch.id}><td>{batch.name} / #{batch.id}</td><td>{batch.section}</td><td>{batch.floorQuantity}</td><td>{batch.backroomQuantity}</td><td><BatchDate key={`${batch.id}-${batch.expirationDate}`} batch={batch} canManage={canManage} onSaved={async()=>{await load(through);onChanged()}}/></td></tr>)}</tbody></table></div>
    {loaded&&<footer className="section-downloads"><span>Export expiration report</span><DownloadLink href={`/api/inventory/expiration-batches/export?through=${through}`} label="Download batch expiration report CSV"/></footer>}
  </section>
}
