import {useEffect,useState} from 'react'
import type {UserResponse} from './types'
import type {Window} from './scheduling'
import {days} from './scheduling'
import {apiJson,errorMessage} from './api'
type Request={id:number;userId:number;name:string;desiredHours:number;status:string;windows:Window[];affectedShifts:string[]}
export default function AvailabilityRequests({user,onChanged}:{user:UserResponse;onChanged:()=>Promise<void>}){
 const [requests,setRequests]=useState<Request[]>([]),[error,setError]=useState(''),[busy,setBusy]=useState(false)
 async function load(){setRequests(await apiJson('/api/scheduling/availability-requests'))}
 useEffect(()=>{const c=new AbortController();apiJson<Request[]>('/api/scheduling/availability-requests',{signal:c.signal}).then(setRequests).catch(e=>{if(!c.signal.aborted)setError(errorMessage(e))});return()=>c.abort()},[])
 async function decide(r:Request,approve:boolean){if(approve&&r.affectedShifts.length&&!window.confirm(`${r.affectedShifts.length} posted shifts fall outside this availability. Approve and review those shifts?`))return;setBusy(true);setError('');try{await apiJson(`/api/scheduling/availability-requests/${r.id}/decision`,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({approve})});await load();await onChanged()}catch(e){setError(errorMessage(e))}finally{setBusy(false)}}
 return <section><h3>Pending availability requests</h3>{error&&<p role="alert">{error}</p>}{requests.length===0&&<p>No pending requests.</p>}{requests.map(r=><details className="entry-form" key={r.id}><summary>{r.name} · {r.desiredHours} desired hours · awaiting approval</summary><div className="availability-grid">{days.map((day,i)=><div key={day}><strong>{day}</strong><p>{r.windows.filter(w=>w.dayOfWeek===i+1).map(w=>`${w.startsAt.slice(0,5)}–${w.endsAt.slice(0,5)}`).join(', ')||'Unavailable'}</p></div>)}</div>{r.affectedShifts.length>0&&<p role="alert">Posted shifts needing review: {r.affectedShifts.join(', ')}</p>}{r.userId!==user.id&&user.role!=='EMPLOYEE'&&<div className="inline-actions"><button disabled={busy} onClick={()=>void decide(r,true)}>Approve availability</button><button disabled={busy} onClick={()=>void decide(r,false)}>Deny request</button></div>}</details>)}</section>
}
