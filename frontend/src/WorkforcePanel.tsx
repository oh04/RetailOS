import { useCallback, useEffect, useState } from 'react'
import SchedulingCalendar from './SchedulingCalendar'
import AttendancePanel from './AttendancePanel'
import RefreshButton from './RefreshButton'
import type { UserResponse } from './types'
import { apiJson,errorMessage } from './api'
import { today } from './dates'

type Policy={anchorDate:string;lengthDays:number;timeZone:string}
type Punch={id:number;userId:number;clockIn:string;clockOut:string|null;scheduledStart?:string;scheduledEnd?:string;arrivalStatus?:string}
type ClockWindow={serverTime:string;shiftId:number|null;startsAt:string|null;endsAt:string|null;opensAt:string|null;canClockIn:boolean;arrivalStatus:string|null;message:string}
type Hours={userId:number;displayName:string;email:string;role:UserResponse['role'];workedSeconds:number;liveSeconds:number;clockedIn:boolean}
type Report={configured:boolean;startDate:string;endDate:string;timeZone:string;asOf:string;people:Hours[]}
export default function WorkforcePanel({user,working=true,page}:{user:UserResponse;working?:boolean;page?:string}) {
  const show=(...pages:string[])=>!page||pages.includes(page)
  const manager=working&&user.role!=='EMPLOYEE',boss=user.role==='BOSS'
  const [policy,setPolicy]=useState<Policy|null>(null)
  const [policyDraft,setPolicyDraft]=useState<Policy|null>(null)
  const [clock,setClock]=useState<Punch[]>([])
  const [clockWindow,setClockWindow]=useState<ClockWindow|null>(null)
  const [hours,setHours]=useState<Report|null>(null)
  const [periodDate,setPeriodDate]=useState(today)
  const [error,setError]=useState(''),[message,setMessage]=useState(''),[busy,setBusy]=useState(false)
  const zone=policy?.timeZone??'America/Los_Angeles'
  const editable=(role:UserResponse['role'])=>boss||role==='EMPLOYEE'
  const load=useCallback(async()=>{
    const [calendar,punch]=await Promise.all([apiJson<Policy|null>('/api/workforce/pay-period'),boss?Promise.resolve([]):apiJson<Punch[]>('/api/workforce/clock')])
    setPolicy(calendar);setClock(punch)
  },[boss])
  useEffect(()=>{
    const controller=new AbortController()
    Promise.all([apiJson<Policy|null>('/api/workforce/pay-period',{signal:controller.signal}),boss?Promise.resolve([]):apiJson<Punch[]>('/api/workforce/clock',{signal:controller.signal})]).then(([calendar,punch])=>{if(!controller.signal.aborted){setPolicy(calendar);setClock(punch)}}).catch(error=>{if(!controller.signal.aborted)setError(errorMessage(error))})
    return()=>controller.abort()
  },[boss])
  useEffect(()=>{
    if(boss)return;const controller=new AbortController()
    const refresh=()=>{apiJson<ClockWindow>('/api/workforce/clock-window',{signal:controller.signal,cache:'no-store'}).then(setClockWindow).catch(error=>{if(!controller.signal.aborted){setClockWindow(null);setError(errorMessage(error))}})}
    refresh();const timer=globalThis.setInterval(refresh,15000);globalThis.addEventListener('focus',refresh)
    return()=>{controller.abort();globalThis.clearInterval(timer);globalThis.removeEventListener('focus',refresh)}
  },[boss])
  async function run(action:()=>Promise<void>,success='Saved.') {
    setBusy(true);setError('');setMessage('')
    try{await action();setMessage(success)}catch(error){setError(errorMessage(error))}finally{setBusy(false)}
  }

  async function loadHours() {setHours(await apiJson<Report>(`/api/workforce/hours?on=${periodDate}`))}
  const display=(value:string)=>new Date(value).toLocaleString(undefined,{timeZone:zone,dateStyle:'medium',timeStyle:'short'})
  return <>
    {!boss&&show('clock')&&<section><h2>Time clock</h2><p>{clock.length?`Clocked in since ${display(clock[0].clockIn)}`:'You are clocked out.'}</p>
      {!clock.length&&clockWindow?.startsAt&&<p>Posted shift: {display(clockWindow.startsAt)}–{clockWindow.endsAt?display(clockWindow.endsAt):'—'}</p>}
      {!clock.length&&clockWindow&&<p>{clockWindow.message}{clockWindow.opensAt?` · Opens ${display(clockWindow.opensAt)}`:''}{clockWindow.canClockIn&&clockWindow.arrivalStatus==='LATE'?' · Clocking in now counts as late.':''}</p>}
      {clock.length>0&&clock[0].arrivalStatus&&<p>Arrival: {clock[0].arrivalStatus==='LATE'?'Late':clock[0].arrivalStatus==='EARLY'?'Early (within the allowed window)':clock[0].arrivalStatus==='ON_TIME'?'On time':'No saved shift'}</p>}
      <button disabled={busy||(!clock.length&&!clockWindow?.canClockIn)} onClick={()=>void run(async()=>{await apiJson(`/api/workforce/clock-${clock.length?'out':'in'}`,{method:'POST'});await load();if(hours)await loadHours()},clock.length?'Clocked out.':'Clocked in.')}>{clock.length?'Clock out':'Clock in'}</button>{!clock.length&&<RefreshButton label="Refresh clock-in availability" disabled={busy} onClick={()=>void run(async()=>{await load();setClockWindow(await apiJson<ClockWindow>('/api/workforce/clock-window',{cache:'no-store'}))},'Clock-in availability updated.')}/>}
      {error&&<p role="alert">{error}</p>}{message&&<p role="status">{message}</p>}
    </section>}
    {boss&&error&&<p role="alert">{error}</p>}{boss&&message&&<p role="status">{message}</p>}
    {show('scheduler','daily','availability','time-off','callouts','store-hours','departments')&&<SchedulingCalendar user={user} working={working} page={page==='store-hours'?'setup-hours':page==='departments'?'setup-departments':page}/>}
    {manager&&show('attendance')&&<AttendancePanel/>}
    {show('hours','pay-period')&&<section><h2>{page==='pay-period'?'Pay periods':manager?'Pay-period hours':'My hours'}</h2>
      {page!=='pay-period'&&<><form className="product-form" onSubmit={event=>{event.preventDefault();void run(loadHours,'Hours loaded.')}}><label>Date in pay period<input required type="date" value={periodDate} onChange={event=>setPeriodDate(event.target.value)}/></label><button disabled={busy}>Load hours</button></form>
      {hours&&!hours.configured&&<p>A boss needs to configure the pay period below. Clock punches are still being recorded.</p>}
      {hours?.configured&&<><p>{hours.startDate} through {hours.endDate} ({hours.timeZone}). As of {new Date(hours.asOf).toLocaleString()}.</p><div className="table-scroll"><table><thead><tr><th>Person</th><th>Email</th><th>Completed hours</th><th>Running hours</th><th>Status</th></tr></thead><tbody>{hours.people.map(person=><tr key={person.userId}><td>{person.displayName||'Name not set'}</td><td>{person.email}</td><td>{(person.workedSeconds/3600).toFixed(2)}</td><td>{(person.liveSeconds/3600).toFixed(2)}</td><td>{person.role==='BOSS'?'Salaried':person.clockedIn?'Clocked in':'Clocked out'}{manager&&person.role!=='BOSS'&&person.clockedIn&&editable(person.role)&&<button disabled={busy} onClick={()=>{if(window.confirm(`Clock out ${person.displayName||person.email} now?`))void run(async()=>{await apiJson(`/api/workforce/clock-out?userId=${person.userId}`,{method:'POST'});await loadHours();await load()},'Clocked out.')}}>Clock out person</button>}</td></tr>)}</tbody></table></div></>}
      </>}{boss&&show('pay-period')&&<details open={page==='pay-period'} className="entry-form"><summary>Configure pay period</summary><form className="product-form" onSubmit={event=>{event.preventDefault();void run(async()=>{await apiJson('/api/workforce/pay-period',{method:'PUT',headers:{'Content-Type':'application/json'},body:JSON.stringify(policyDraft??policy??{anchorDate:today(),lengthDays:14,timeZone:zone})});await load();await loadHours()},'Pay-period settings saved.')}}>
        <label>Period starts<input required type="date" value={(policyDraft??policy)?.anchorDate??today()} onChange={event=>setPolicyDraft({...policyDraft??policy??{anchorDate:today(),lengthDays:14,timeZone:zone},anchorDate:event.target.value})}/></label><label>Length<select value={(policyDraft??policy)?.lengthDays??14} onChange={event=>setPolicyDraft({...policyDraft??policy??{anchorDate:today(),lengthDays:14,timeZone:zone},lengthDays:Number(event.target.value)})}><option value={7}>Weekly</option><option value={14}>Every two weeks</option><option value={28}>Every four weeks</option></select></label><label>Time zone<input required value={(policyDraft??policy)?.timeZone??zone} onChange={event=>setPolicyDraft({...policyDraft??policy??{anchorDate:today(),lengthDays:14,timeZone:zone},timeZone:event.target.value})}/></label><button disabled={busy}>Save pay period</button>
      </form></details>}
    </section>}
  </>
}
