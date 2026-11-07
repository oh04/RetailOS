import type {ButtonHTMLAttributes} from 'react'
export default function RefreshButton({label,busy=false,className='',...props}:ButtonHTMLAttributes<HTMLButtonElement>&{label:string;busy?:boolean}){
 return <button type="button" {...props} className={`icon-button refresh-action ${className}`} aria-label={label} title={label} aria-busy={busy}><svg className={busy?'icon-spinning':''} width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true"><path d="M20 5v5h-5"/><path d="M19.3 10A7.5 7.5 0 1 0 19 16M20 10l-3-3"/></svg></button>
}
