import RefreshButton from './RefreshButton'
import { useCallback,useEffect,useRef,useState } from 'react'
import Pagination from './Pagination'
import { usePreferences } from './PreferencesContext'
import { apiJson,errorMessage } from './api'
type Pull={productId:number;name:string;section:string;floorQuantity:number;floorCapacity:number;backroomQuantity:number;alertAt:number;alertPercent:number;pullQuantity:number;price:number}
type Transfer={id:number;productId:number;name:string;quantity:number;completedQuantity:number;actorId:number;actorEmail:string;status:string;startedAt:string}
export default function BackroomPanel({refreshVersion,onChanged}:{refreshVersion:number;onChanged:()=>void}) {
  const {settings}=usePreferences()
  const [page,setPage]=useState(0),[size,setSize]=useState<number|null>(null)
  const pageSize=size??settings.pageSize
  const [items,setItems]=useState<Pull[]>([]),[active,setActive]=useState<Transfer[]>([])
  const [placed,setPlaced]=useState<Record<number,string>>({})
  const [error,setError]=useState(''),[message,setMessage]=useState(''),[busy,setBusy]=useState(false)
  const request=useRef<AbortController|null>(null)
  const load=useCallback(async()=>{
    request.current?.abort();const controller=new AbortController();request.current=controller
    setBusy(true)
    try{const [priorities,pending]=await Promise.all([apiJson<Pull[]>('/api/backroom/priorities',{signal:controller.signal}),apiJson<Transfer[]>('/api/backroom/pulls',{signal:controller.signal})]);if(!controller.signal.aborted){setItems(priorities);setActive(pending)}}catch(error){if(!controller.signal.aborted)setError(errorMessage(error))}finally{if(!controller.signal.aborted)setBusy(false)}
  },[])
  useEffect(()=>{
    // Reload priorities and reservations when store quantities change.
    // eslint-disable-next-line react-hooks/set-state-in-effect
    void load();return()=>request.current?.abort()
  },[load,refreshVersion])
  async function action(url:string,payload:unknown,success:string){setBusy(true);setError('');setMessage('');try{await apiJson(url,{method:'POST',headers:{'Content-Type':'application/json'},...(payload?{body:JSON.stringify(payload)}:{})});setMessage(success);onChanged();await load()}catch(error){await load();setError(errorMessage(error))}finally{setBusy(false)}}
  const currentPage=Math.min(page,Math.max(0,Math.ceil(items.length/pageSize)-1))
  return <section><h2>Priority pulls</h2><RefreshButton label="Refresh priorities" disabled={busy} busy={busy} onClick={()=>{setError('');void load()}}/>
    {error&&<p role="alert">{error}</p>}{message&&<p role="status">{message}</p>}
    {active.length>0&&<><h3>Pulls in progress</h3><div className="table-scroll"><table><thead><tr><th>Product</th><th>Started by</th><th>Reserved</th><th>Actually placed</th><th>Finish</th></tr></thead><tbody>{active.map(pull=><tr key={pull.id}><td>{pull.name}</td><td>{pull.actorEmail}</td><td>{pull.quantity}</td><td><input aria-label={`Placed quantity for ${pull.name}`} type="number" min="1" max={pull.quantity} step="1" value={placed[pull.id]??String(pull.quantity)} onChange={event=>setPlaced({...placed,[pull.id]:event.target.value})} disabled={busy}/></td><td className="row-actions"><button disabled={busy||!Number.isInteger(Number(placed[pull.id]??pull.quantity))||Number(placed[pull.id]??pull.quantity)<1||Number(placed[pull.id]??pull.quantity)>pull.quantity} onClick={()=>void action(`/api/backroom/pulls/${pull.id}/complete`,{quantity:Number(placed[pull.id]??pull.quantity)},`${pull.name}: placement confirmed.`)}>Placed on shelf</button><button disabled={busy} onClick={()=>{if(window.confirm('Cancel this pull and release its reservation?'))void action(`/api/backroom/pulls/${pull.id}/cancel`,null,'Pull cancelled; stock quantities unchanged.')}}>Cancel pull</button></td></tr>)}</tbody></table></div></>}
    <h3>Ready to start</h3>{!busy&&!error&&items.length===0&&<p className="empty-state">No unclaimed pulls needed right now.</p>}
    <div className="table-scroll"><table><thead><tr><th>Product</th><th>Section</th><th>On floor / capacity</th><th>Backroom</th><th>Alert at</th><th>Pull</th></tr></thead><tbody>{items.slice(currentPage*pageSize,(currentPage+1)*pageSize).map(item=><tr key={item.productId}><td>{item.name}</td><td>{item.section}</td><td>{item.floorQuantity} / {item.floorCapacity}</td><td>{item.backroomQuantity}</td><td>{item.alertAt} units ({item.alertPercent}%)</td><td><button disabled={busy} onClick={()=>void action(`/api/backroom/priorities/${item.productId}/pull`,null,`${item.name}: reserved ${item.pullQuantity} units. Confirm after placing them on the shelf.`)}>Start pull · {item.pullQuantity} units</button></td></tr>)}</tbody></table></div>
    <Pagination data={{page:currentPage,totalPages:Math.ceil(items.length/pageSize),totalItems:items.length}} disabled={busy} onPage={setPage} pageSize={pageSize} onSizeChange={value=>{setSize(value);setPage(0)}}/>
  </section>
}
