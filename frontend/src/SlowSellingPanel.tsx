import { useEffect,useState } from 'react'
import { apiJson,errorMessage } from './api'
import RefreshButton from './RefreshButton'
type Row={id:number;name:string;section:string;floorQuantity:number;backroomQuantity:number;lastSoldAt:string|null;trackingSince:string;daysWithoutSales:number}
type Report={thresholdDays:number;items:Row[]}
export default function SlowSellingPanel({onOpen}:{onOpen:(id:number)=>void}){
 const [report,setReport]=useState<Report|null>(null),[error,setError]=useState(''),[busy,setBusy]=useState(false)
 async function load(){setBusy(true);setError('');try{setReport(await apiJson<Report>('/api/inventory/slow-selling'))}catch(e){setError(errorMessage(e))}finally{setBusy(false)}}
 useEffect(()=>{const c=new AbortController();apiJson<Report>('/api/inventory/slow-selling',{signal:c.signal}).then(setReport).catch(e=>{if(!c.signal.aborted)setError(errorMessage(e))});return()=>c.abort()},[])
 return <section><div className="calendar-title"><h2>Slow-selling products</h2><RefreshButton label="Refresh slow-selling products" busy={busy} disabled={busy} onClick={()=>void load()}/></div>{error&&<p role="alert">{error}</p>}{report&&<><p>In-stock products without a recorded sale for {report.thresholdDays} days.</p>{!report.items.length?<p>No products meet this threshold yet.</p>:<div className="table-scroll"><table><thead><tr><th>Product</th><th>Section</th><th>Stock</th><th>Last sold</th><th>Days without sales</th></tr></thead><tbody>{report.items.map(p=><tr key={p.id}><td><button className="product-name" onClick={()=>onOpen(p.id)}>{p.name}</button></td><td>{p.section}</td><td>{p.floorQuantity+p.backroomQuantity}</td><td>{p.lastSoldAt?new Date(p.lastSoldAt).toLocaleDateString():'None recorded'}</td><td>{p.daysWithoutSales}</td></tr>)}</tbody></table></div>}</>}</section>
}
