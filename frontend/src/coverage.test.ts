import { expect,it } from 'vitest'
import { coverageSlots,coverageSummary,slotState } from './coverage'
import type { CalendarEntry } from './scheduling'
const hours={dayOfWeek:1,opensAt:'09:00',closesAt:'17:00',closed:false}
function person(id:number,breaks:CalendarEntry['breaks']=[]):CalendarEntry{return {id,shiftId:null,userId:id,name:`Person ${id}`,role:'EMPLOYEE',departmentId:1,department:'Grocery',startsAt:'2030-06-03T09:00:00-07:00',endsAt:'2030-06-03T17:00:00-07:00',note:'',published:false,editable:true,calledOut:false,breaks}}
const meal={kind:'MEAL' as const,startsAt:'2030-06-03T12:00:00-07:00',endsAt:'2030-06-03T12:30:00-07:00'}
it('subtracts meals and paid rests from available coverage',()=>{
  const values=coverageSlots([person(1,[meal]),person(2)],1,'2030-06-03',hours,2)
  expect(coverageSummary(values).gapMinutes).toBe(30)
  expect(values.find(s=>s.start===720)).toMatchObject({working:1,meals:1,missing:1})
})
it('distinguishes a covered break overlap from an actual staffing gap',()=>{
  const values=coverageSlots([person(1,[meal]),person(2,[meal]),person(3)],1,'2030-06-03',hours,1)
  const lunch=values.find(s=>s.start===720)!
  expect(slotState(lunch)).toBe('overlap')
  expect(coverageSummary(values)).toMatchObject({gapMinutes:0,overlapMinutes:30})
  expect(slotState({...lunch,missing:1})).toBe('gap')
})
it('excludes callouts and other departments and respects half-open intervals',()=>{
  const values=coverageSlots([{...person(1),calledOut:true},{...person(2),departmentId:2},person(3,[meal])],1,'2030-06-03',hours,1)
  expect(values.find(s=>s.start===720)?.working).toBe(0)
  expect(values.find(s=>s.start===750)?.working).toBe(1)
  expect(coverageSlots([],1,'2030-06-03',{...hours,closed:true},1)).toEqual([])
})

it('uses staff working windows before and after customer opening hours',()=>{
 const values=coverageSlots([],1,'2030-06-03',{dayOfWeek:1,opensAt:'09:00',closesAt:'21:00',closed:false,staffStarts:'07:00',staffEnds:'23:00',staffClosed:false},1)
 expect(values[0].start).toBe(7*60)
 expect(values.at(-1)?.end).toBe(23*60)
 expect(coverageSlots([],1,'2030-06-03',{dayOfWeek:1,opensAt:'09:00',closesAt:'21:00',closed:true,staffStarts:'07:00',staffEnds:'23:00',staffClosed:false},1)).not.toHaveLength(0)
})
