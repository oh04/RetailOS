import {useEffect,useRef,useState} from 'react'
export type NavigationGroup={id:string;label:string;items:{id:string;label:string}[]}
export default function WorkspaceNavigation({groups,value,onChange}:{groups:NavigationGroup[];value:string;onChange:(id:string)=>void}){
 const root=useRef<HTMLDivElement>(null),closeTimer=useRef<ReturnType<typeof setTimeout>|null>(null)
 const cancelClose=()=>{if(closeTimer.current!==null){clearTimeout(closeTimer.current);closeTimer.current=null}}
 useEffect(()=>()=>{if(closeTimer.current!==null)clearTimeout(closeTimer.current)},[])
 const [open,setOpen]=useState<string|null>(null)
 const active=groups.find(group=>group.items.some(item=>item.id===value))??groups[0]
 const choose=(id:string)=>{cancelClose();onChange(id);setOpen(null);requestAnimationFrame(()=>root.current?.querySelector<HTMLButtonElement>('.workspace-subnav button[aria-current="page"]')?.focus())}
 return <div ref={root} className="workspace-navigation"><nav className="workspace-nav" aria-label="Workspace">{groups.map(group=><div className="nav-group" key={group.id} onMouseEnter={()=>{cancelClose();setOpen(group.id)}} onMouseLeave={()=>{cancelClose();closeTimer.current=setTimeout(()=>setOpen(current=>current===group.id?null:current),150)}} onFocusCapture={cancelClose} onBlur={event=>{const wrapper=event.currentTarget;requestAnimationFrame(()=>{if(!wrapper.contains(document.activeElement))setOpen(current=>current===group.id?null:current)})}} onKeyDown={event=>{if(event.key==='Escape'){event.currentTarget.querySelector('button')?.focus();setOpen(null)}}}>
 <button type="button" aria-current={active.id===group.id?'page':undefined} aria-expanded={open===group.id} aria-controls={`nav-${group.id}`} onFocus={()=>setOpen(group.id)} onClick={()=>choose(group.items[0].id)} onKeyDown={event=>{if(event.key==='ArrowDown'){event.preventDefault();setOpen(group.id);const wrapper=event.currentTarget.parentElement;requestAnimationFrame(()=>wrapper?.querySelector<HTMLButtonElement>('.nav-dropdown button')?.focus())}}}>{group.label}<svg width="12" height="12" viewBox="0 0 12 12" fill="none" stroke="currentColor" aria-hidden="true"><path d="m3 4.5 3 3 3-3"/></svg></button>
 {open===group.id&&<div className="nav-dropdown" id={`nav-${group.id}`} aria-label={`${group.label} shortcuts`}>{group.items.map(item=><button type="button" key={item.id} onClick={()=>choose(item.id)}>{item.label}</button>)}</div>}
 </div>)}</nav><nav className="workspace-subnav" aria-label={`${active.label} sections`}>{active.items.map(item=><button type="button" key={item.id} aria-current={value===item.id?'page':undefined} onClick={()=>choose(item.id)}>{item.label}</button>)}</nav></div>
}
