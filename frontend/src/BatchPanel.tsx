import { useCallback,useEffect,useState } from 'react'
import { apiJson,errorMessage } from './api'
import type { Product } from './types'
export type Batch={id:number;productId:number;name:string;section:string;floorQuantity:number;backroomQuantity:number;expirationDate:string|null;receivedAt:string}
export function BatchDate({batch,canManage,onSaved}:{batch:Batch;canManage:boolean;onSaved:()=>Promise<void>}) {
  const [date,setDate]=useState(batch.expirationDate??''),[busy,setBusy]=useState(false),[error,setError]=useState('')
  async function save(){setBusy(true);setError('');try{await apiJson(`/api/inventory/batches/${batch.id}/expiration`,{method:'PATCH',headers:{'Content-Type':'application/json'},body:JSON.stringify({expirationDate:date||null})});await onSaved()}catch(error){setError(errorMessage(error))}finally{setBusy(false)}}
  if(!canManage)return <>{batch.expirationDate??'No expiration date'}</>
  return <><div className="inline-actions"><input aria-label={`Expiration for batch ${batch.id}`} type="date" value={date} disabled={busy} onChange={event=>setDate(event.target.value)}/><button disabled={busy||date===(batch.expirationDate??'')} onClick={()=>void save()}>Save date</button></div>{error&&<p role="alert">{error}</p>}</>
}
export default function BatchPanel({product,canManage,onChanged,onClose}:{product:Product;canManage:boolean;onChanged:()=>void;onClose:()=>void}) {
  const [items,setItems]=useState<Batch[]>([]),[error,setError]=useState(''),[busy,setBusy]=useState(false)
  const [floor,setFloor]=useState('0'),[back,setBack]=useState('0'),[date,setDate]=useState('')
  const load=useCallback(async()=>{setItems(await apiJson<Batch[]>(`/api/products/${product.id}/batches`))},[product.id])
  useEffect(()=>{
    const controller=new AbortController()
    apiJson<Batch[]>(`/api/products/${product.id}/batches`,{signal:controller.signal}).then(data=>{if(!controller.signal.aborted)setItems(data)}).catch(error=>{if(!controller.signal.aborted)setError(errorMessage(error))})
    return()=>controller.abort()
  },[product.id])
  async function saved(){await load();onChanged()}
  return <section><h2>Batches: {product.name}</h2><button onClick={onClose}>Close batches</button>{error&&<p role="alert">{error}</p>}
    {canManage&&<form className="product-form" onSubmit={event=>{event.preventDefault();setBusy(true);setError('');void apiJson(`/api/products/${product.id}/batches`,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({floorQuantity:Number(floor),backroomQuantity:Number(back),expirationDate:date||null})}).then(async()=>{setFloor('0');setBack('0');setDate('');await saved()}).catch(error=>setError(errorMessage(error))).finally(()=>setBusy(false))}}>
      <label>Receive onto floor<input required type="number" min="0" max="2147483647" value={floor} onChange={event=>setFloor(event.target.value)}/></label><label>Receive into backroom<input required type="number" min="0" max="2147483647" value={back} onChange={event=>setBack(event.target.value)}/></label><label>Batch expires<input type="date" value={date} onChange={event=>setDate(event.target.value)}/></label><button disabled={busy}>Receive batch</button>
    </form>}
    <div className="table-scroll"><table><thead><tr><th>Batch</th><th>On floor</th><th>In backroom</th><th>Expires</th><th>Received</th></tr></thead><tbody>{items.map(batch=><tr key={batch.id}><td>{batch.id}</td><td>{batch.floorQuantity}</td><td>{batch.backroomQuantity}</td><td><BatchDate key={`${batch.id}-${batch.expirationDate}`} batch={batch} canManage={canManage} onSaved={saved}/></td><td>{new Date(batch.receivedAt).toLocaleDateString()}</td></tr>)}</tbody></table></div>
  </section>
}
