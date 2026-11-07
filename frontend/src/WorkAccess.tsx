import {useEffect,useState} from 'react'
import type {UserResponse} from './types'
import {apiJson,errorMessage} from './api'
import Workspace from './Workspace'
import WorkforcePanel from './WorkforcePanel'
import SettingsPanel from './SettingsPanel'
import RefreshButton from './RefreshButton'
import WorkspaceNavigation from './WorkspaceNavigation'
type Access={working:boolean;clockedIn:boolean;salaried:boolean;role?:UserResponse['role']}
const WORK_ACCESS_CHANGED='retailos:work-access-changed'
function AccountAccess({user}:{user:UserResponse}){
 const [access,setAccess]=useState<Access|null>(null),[error,setError]=useState(''),[view,setView]=useState('clock')
 const [retry,setRetry]=useState(0)
 useEffect(()=>{
  const controller=new AbortController();let version=0
  const refresh=()=>{const current=++version;apiJson<Access>('/api/workforce/access',{signal:controller.signal,cache:'no-store'}).then(value=>{if(!controller.signal.aborted&&current===version){if(typeof value.working!=='boolean')throw new Error('Could not verify clock status');setAccess(value);setError('')}}).catch(e=>{if(!controller.signal.aborted&&current===version){setAccess(null);setError(errorMessage(e))}})}
  refresh();const interval=window.setInterval(refresh,15000)
  const changed=()=>{setAccess(null);refresh()}
  window.addEventListener(WORK_ACCESS_CHANGED,changed);window.addEventListener('focus',refresh)
  return()=>{controller.abort();window.clearInterval(interval);window.removeEventListener(WORK_ACCESS_CHANGED,changed);window.removeEventListener('focus',refresh)}
 },[retry])
 if(!access)return <main className="app"><p>{error||'Checking your clock status…'}</p>{error&&<RefreshButton label="Retry clock status" onClick={()=>setRetry(v=>v+1)}/>}</main>
 const account={...user,role:access.role??user.role}
 if(access.working)return <Workspace key={account.role} user={account}/>
 const groups=[{id:'personal',label:'My work',items:[{id:'clock',label:'Time clock'},{id:'scheduler',label:'My schedule'},{id:'hours',label:'My hours'},{id:'availability',label:'Availability'},{id:'time-off',label:'Time off'},{id:'callouts',label:'My callouts'}]},{id:'settings',label:'Settings',items:[{id:'settings',label:'My account'}]}]
 return <main className="app"><header><h1>RetailOS</h1><span className="badge">Off duty</span></header><WorkspaceNavigation groups={groups} value={view} onChange={setView}/>{view!=='settings'&&<WorkforcePanel key={view} user={account} working={false} page={view}/>}<div hidden={view!=='settings'}><SettingsPanel canManage={false} onDemo={()=>{}}/></div></main>
}
export default function WorkAccess({user}:{user:UserResponse}){return <AccountAccess user={user}/>}
