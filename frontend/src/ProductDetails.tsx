import { useEffect,useState } from 'react'
import type { Product } from './types'
import { apiJson,errorMessage } from './api'
import InlineProductField from './InlineProductField'
import BatchPanel from './BatchPanel'
import StockHistoryPanel from './StockHistoryPanel'
type Info={product:Product;trackingSince:string;lastSoldAt:string|null}
export default function ProductDetails({product,canManage,onBack,onSaved,onDelete,revision}:{product:Product;canManage:boolean;onBack:()=>void;onSaved:(p:Product)=>void;onDelete:()=>void;revision:number}){
 const [info,setInfo]=useState<Info|null>(null),[error,setError]=useState(''),[sections,setSections]=useState<string[]>([product.category])
 useEffect(()=>{const controller=new AbortController();apiJson<Info>(`/api/products/${product.id}/details`,{signal:controller.signal}).then(setInfo).catch(e=>{if(!controller.signal.aborted)setError(errorMessage(e))});return()=>controller.abort()},[product.id,revision])
 useEffect(()=>{if(!canManage)return;const controller=new AbortController();apiJson<{name:string}[]>('/api/sections',{signal:controller.signal}).then(s=>setSections(s.map(v=>v.name))).catch(e=>{if(!controller.signal.aborted)setError(errorMessage(e))});return()=>controller.abort()},[canManage])
 const current=info?.product??product
 return <section className="product-details"><button onClick={onBack}>← Back to products</button><h2>{current.name}</h2>{error&&<p role="alert">{error}</p>}<dl className="product-detail-fields">{([['name','Name'],['category','Section'],['quantity','On floor'],['floorCapacity','Floor capacity'],['backroomQuantity','Backroom'],['price','Price'],['alertPercent','Alert percentage']] as const).map(([field,label])=><div key={field}><dt>{label}</dt><dd><InlineProductField product={current} field={field} label={label} canManage={canManage} sections={sections} onSaved={p=>{setInfo(v=>v?{...v,product:p}:null);onSaved(p)}}/></dd></div>)}<div><dt>Last sold</dt><dd>{info?info.lastSoldAt?new Date(info.lastSoldAt).toLocaleString('en-US',{timeZone:'America/Los_Angeles'}):'No sale recorded since tracking began':'Loading…'}</dd></div><div><dt>Sales tracking began</dt><dd>{info?new Date(info.trackingSince).toLocaleDateString():'Loading…'}</dd></div></dl><BatchPanel product={current} canManage={canManage} onClose={onBack} onChanged={()=>onSaved(current)}/><details><summary>Stock activity</summary><StockHistoryPanel product={current} onClose={onBack}/></details>{canManage&&<button className="danger" onClick={onDelete}>Delete product</button>}</section>
}
