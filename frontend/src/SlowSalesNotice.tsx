import { useEffect,useState } from 'react'
import { apiJson } from './api'
export default function SlowSalesNotice({revision,onOpen}:{revision:number;onOpen:()=>void}){
 const [count,setCount]=useState(0)
 useEffect(()=>{const c=new AbortController();const load=()=>apiJson<{items:unknown[]}>('/api/inventory/slow-selling',{signal:c.signal}).then(r=>setCount(Array.isArray(r.items)?r.items.length:0)).catch(()=>setCount(0));void load();const timer=window.setInterval(()=>void load(),60000);return()=>{c.abort();clearInterval(timer)}},[revision])
 return count>0?<button className="slow-sales-notice" onClick={onOpen}>{count} slow-selling product{count===1?'':'s'} to review →</button>:null
}
