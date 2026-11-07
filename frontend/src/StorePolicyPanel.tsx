import { useEffect,useState } from 'react'
import { apiJson,errorMessage } from './api'
type Policy={defaultWeeklyHours:number;slowSalesDays:number}
export default function StorePolicyPanel(){
 const [policy,setPolicy]=useState<Policy|null>(null),[busy,setBusy]=useState(false),[error,setError]=useState(''),[message,setMessage]=useState('')
 useEffect(()=>{const c=new AbortController();apiJson<Policy>('/api/store-policy',{signal:c.signal}).then(setPolicy).catch(e=>{if(!c.signal.aborted)setError(errorMessage(e))});return()=>c.abort()},[])
 async function save(){if(!policy)return;setBusy(true);setError('');try{setPolicy(await apiJson<Policy>('/api/store-policy',{method:'PUT',headers:{'Content-Type':'application/json'},body:JSON.stringify(policy)}));setMessage('Store defaults saved. Existing weekly budgets are kept.')}catch(e){setError(errorMessage(e))}finally{setBusy(false)}}
 return <section><h2>Store defaults</h2>{error&&<p role="alert">{error}</p>}{message&&<p role="status">{message}</p>}{policy&&<form className="product-form" onSubmit={e=>{e.preventDefault();void save()}}><label>Default weekly hours budget<input required type="number" min="0" max="10000" step="1" value={policy.defaultWeeklyHours} onChange={e=>setPolicy({...policy,defaultWeeklyHours:Number(e.target.value)})}/></label><label>Notify after days without a sale<input required type="number" min="1" max="3650" step="1" value={policy.slowSalesDays} onChange={e=>setPolicy({...policy,slowSalesDays:Number(e.target.value)})}/></label><button disabled={busy}>Save store defaults</button></form>}</section>
}
