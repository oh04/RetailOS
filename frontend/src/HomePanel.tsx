import { useEffect,useState } from 'react'
import { apiJson,errorMessage } from './api'
import SummaryPanel from './SummaryPanel'
type Home={date:string;scheduledToday:number;clockedIn:number;tasks:{title:string;priority:string;due_date:string|null}[]}
export default function HomePanel({revision,onNavigate}:{revision:number;onNavigate:(target:string)=>void}){
 const [home,setHome]=useState<Home|null>(null),[error,setError]=useState('')
 useEffect(()=>{const c=new AbortController();apiJson<Home>('/api/home',{signal:c.signal}).then(setHome).catch(e=>{if(!c.signal.aborted)setError(errorMessage(e))});return()=>c.abort()},[revision])
 return <div className="home-overview"><div className="home-welcome"><h2>Your store today</h2>{home&&<p>{home.date} · <button onClick={()=>onNavigate('daily')}>{home.scheduledToday} shifts today</button> · <button onClick={()=>onNavigate('hours')}>{home.clockedIn} clocked in</button></p>}</div>{error&&<p role="alert">{error}</p>}<SummaryPanel compact refreshVersion={revision} onNavigate={onNavigate}/>{home?.tasks?.length?<section className="home-attention"><h3>Next up</h3>{home.tasks.map((t,i)=><button key={i} onClick={()=>onNavigate('tasks')}><span>{t.title}</span><small>{t.priority.toLowerCase()}{t.due_date?` · ${t.due_date}`:''}</small></button>)}</section>:null}</div>
}
