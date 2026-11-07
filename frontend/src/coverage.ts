import type { CalendarEntry,StoreHours } from './scheduling'
import { storeDate,storeTime,workingHours } from './scheduling'
export type CoverageSlot={start:number;end:number;working:number;meals:number;rests:number;missing:number;overlap:boolean}
export function minutes(time:string){const [hour,minute]=time.split(':').map(Number);return hour*60+minute}
export function clockLabel(minute:number){const hour=Math.floor(minute/60),part=minute%60;return `${hour%12||12}${part?`:${String(part).padStart(2,'0')}`:''}${hour<12?'a':'p'}`}
export function timeInput(minute:number){return `${String(Math.floor(minute/60)).padStart(2,'0')}:${String(minute%60).padStart(2,'0')}`}
export function coverageSlots(entries:CalendarEntry[],departmentId:number,date:string,hours:StoreHours,minimum:number):CoverageSlot[]{
  hours=workingHours(hours)
  if(hours.closed)return []
  const shifts=entries.filter(e=>e.departmentId===departmentId&&storeDate(e.startsAt)===date&&!e.calledOut).map(e=>({start:minutes(storeTime(e.startsAt)),end:minutes(storeTime(e.endsAt)),breaks:e.breaks.map(p=>({kind:p.kind,start:minutes(storeTime(p.startsAt)),end:minutes(storeTime(p.endsAt))}))}))
  const slots:CoverageSlot[]=[]
  for(let start=minutes(hours.opensAt);start<minutes(hours.closesAt);start+=5){let working=0,meals=0,rests=0
    for(const shift of shifts){if(start<shift.start||start>=shift.end)continue;const pause=shift.breaks.find(p=>start>=p.start&&start<p.end);if(!pause)working++;else if(pause.kind==='MEAL')meals++;else rests++}
    slots.push({start,end:Math.min(start+5,minutes(hours.closesAt)),working,meals,rests,missing:Math.max(0,minimum-working),overlap:meals+rests>1})
  }
  return slots
}
export function slotState(slot:CoverageSlot){return slot.missing>0?'gap':slot.overlap?'overlap':'covered'}
export function coverageSummary(slots:CoverageSlot[]){const gapMinutes=slots.filter(s=>s.missing>0).reduce((total,s)=>total+s.end-s.start,0),overlapMinutes=slots.filter(s=>s.overlap).reduce((total,s)=>total+s.end-s.start,0);return {gapMinutes,overlapMinutes,minimumWorking:slots.length?Math.min(...slots.map(s=>s.working)):0}}
export function durationLabel(value:number){return value>=60?`${Math.floor(value/60)}h${value%60?` ${value%60}m`:''}`:`${value}m`}
