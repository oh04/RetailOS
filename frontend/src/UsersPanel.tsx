import { useState } from 'react'
import type { UserResponse } from './types'
import { usePagedResource } from './usePagedResource'
import Pagination from './Pagination'
import { apiJson, errorMessage } from './api'
export type Contact = UserResponse & { displayName: string; phone: string; active: boolean; pendingActivation?:boolean }
export default function UsersPanel({ isBoss = false, onChanged = () => {} }: { isBoss?: boolean; onChanged?: () => void }) {
  const users = usePagedResource<Contact>('/api/users')
  const [newName,setNewName]=useState(''),[newRole,setNewRole]=useState('EMPLOYEE'),[invitation,setInvitation]=useState<{employeeId:string;activationCode:string;expiresAt:string}|null>(null)
  async function provision(path:string,payload?:unknown){setBusy(true);setError('');setInvitation(null);try{setInvitation(await apiJson(path,{method:'POST',headers:{'Content-Type':'application/json'},...(payload?{body:JSON.stringify(payload)}:{})}));setNewName('');await users.refresh()}catch(e){setError(errorMessage(e))}finally{setBusy(false)}}
  const [role,setRole]=useState('')
  const [busy,setBusy]=useState(false)
  const [error,setError]=useState('')
  const [message,setMessage]=useState('')
  async function change(id:number,method:string,payload?:unknown) {
    setBusy(true); setError(''); setMessage('')
    try { await apiJson(`/api/users/${id}${method==='PATCH'?'/role':''}`,{method,headers:{'Content-Type':'application/json'},...(payload?{body:JSON.stringify(payload)}:{})}); setMessage('Account updated.'); onChanged(); await users.refresh() }
    catch(error) { setError(errorMessage(error)) } finally { setBusy(false) }
  }
  return <section><h2>People</h2>
    {isBoss&&<details className="entry-form"><summary>Create new user</summary><form className="product-form" onSubmit={e=>{e.preventDefault();void provision('/api/users/provision',{displayName:newName,role:newRole})}}><label>Name<input required maxLength={100} value={newName} onChange={e=>setNewName(e.target.value)}/></label><label>New user role<select value={newRole} onChange={e=>setNewRole(e.target.value)}><option value="EMPLOYEE">Employee</option><option value="MANAGER">Manager</option></select></label><button disabled={busy}>Create user</button></form></details>}
    {invitation&&<div className="entry-form" role="status"><h3>Give these details directly to the new user</h3><p>Employee ID: <strong>{invitation.employeeId}</strong></p><p>One-time activation code: <code>{invitation.activationCode}</code></p><p>Expires {new Date(invitation.expiresAt).toLocaleDateString()}. Shown only now; a new code invalidates the old one.</p><button onClick={()=>setInvitation(null)}>Dismiss code</button></div>}

    <form className="product-form" onSubmit={event=>{event.preventDefault();void users.load(0,{role})}}><label>Role<select value={role} onChange={event=>setRole(event.target.value)}><option value="">All roles</option><option>EMPLOYEE</option><option>MANAGER</option><option>BOSS</option></select></label><button disabled={busy||users.loading}>Load people</button></form>
    {(error||users.error)&&<p role="alert">{error||users.error}</p>}{message&&<p role="status">{message}</p>}
    <div className="table-scroll"><table><thead><tr><th>ID</th><th>Name</th><th>Email</th><th>Phone</th><th>Role</th><th>Actions</th></tr></thead><tbody>{users.data?.items.map(user=><tr key={user.id}><td>{user.employeeId??String(user.id).padStart(7,'0')}</td><td>{user.displayName||'Name not set'}</td><td>{user.pendingActivation?'Awaiting activation':user.email}</td><td>{user.phone||'Not set'}</td><td>{isBoss?<select aria-label={`Role for ${user.email}`} value={user.role} disabled={busy} onChange={event=>{if(window.confirm(`Change ${user.email} to ${event.target.value}?`))void change(user.id,'PATCH',{role:event.target.value})}}><option>EMPLOYEE</option><option>MANAGER</option><option>BOSS</option></select>:user.role}</td><td className="row-actions">{isBoss&&user.pendingActivation&&<button disabled={busy} onClick={()=>void provision(`/api/users/${user.id}/activation-code`)}>New activation code</button>}{isBoss&&<button className="danger" disabled={busy} onClick={()=>{if(window.confirm(`Delete ${user.displayName||user.email}'s account? They will lose access; recorded hours and history will remain.`))void change(user.id,'DELETE')}}>Delete account</button>}</td></tr>)}</tbody></table></div>
    {users.data?.totalItems===0&&<p>No people match.</p>}
    <Pagination pageSize={users.pageSize} onSizeChange={users.setPageSize} data={users.data} disabled={busy||users.loading} onPage={page=>void users.load(page)}/>
  </section>
}
