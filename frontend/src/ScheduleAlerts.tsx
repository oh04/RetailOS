import { useEffect,useState } from 'react'
import { apiJson,errorMessage } from './api'
type Notification={id:number;message:string;calloutId:number|null;seen:boolean;createdAt:string}
export default function ScheduleAlerts({onOpen}:{onOpen:()=>void}){
  const [items,setItems]=useState<Notification[]>([]),[error,setError]=useState('')
  useEffect(()=>{const controller=new AbortController();const load=()=>{apiJson<Notification[]>('/api/scheduling/notifications',{signal:controller.signal}).then(data=>{if(!controller.signal.aborted)setItems(Array.isArray(data)?data:[])}).catch(error=>{if(!controller.signal.aborted)setError(errorMessage(error))})};load();const timer=window.setInterval(load,30000);return()=>{window.clearInterval(timer);controller.abort()}},[])
  const unread=items.filter(item=>!item.seen)
  if(unread.length===0)return error?<p className="field-help">Schedule alerts could not refresh. Open Shifts to check callouts.</p>:null
  return <aside className="schedule-alerts" aria-label="Schedule alerts"><strong>{unread.length} schedule alert(s)</strong>{unread.map(item=><div className="inline-actions" key={item.id}><span>{item.message}</span><button onClick={()=>{window.dispatchEvent(new Event('retailos:schedule-refresh'));onOpen()}}>Open schedule</button><button onClick={()=>{void apiJson(`/api/scheduling/notifications/${item.id}/read`,{method:'POST'}).then(()=>setItems(items.map(value=>value.id===item.id?{...value,seen:true}:value))).catch(error=>setError(errorMessage(error)))}}>Dismiss</button></div>)}{error&&<p role="alert">{error}</p>}</aside>
}
