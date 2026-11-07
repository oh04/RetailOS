import type { UserResponse } from './types'
export type Department={id:number;name:string;minimumStaff:number;managerId:number|null}
export type StoreHours={dayOfWeek:number;opensAt:string;closesAt:string;closed:boolean;staffStarts?:string;staffEnds?:string;staffClosed?:boolean}
export type Window={dayOfWeek:number;startsAt:string;endsAt:string}
export type SchedulePerson={id:number;name:string;email:string;role:UserResponse['role'];desiredHours:number;departmentIds:number[];availability:Window[];unavailableDates:string[];birthday?:string|null;schoolStarts?:string;schoolEnds?:string;workPermitUntil?:string|null}
export type Configuration={timeZone:string;departments:Department[];storeHours:StoreHours[];people:SchedulePerson[]}
export type Pause={kind:'REST'|'MEAL';startsAt:string;endsAt:string}
export type CalendarEntry={id:number;shiftId:number|null;userId:number;name:string;role:UserResponse['role'];departmentId:number;department:string;startsAt:string;endsAt:string;note:string;published:boolean;editable:boolean;calledOut:boolean;breaks:Pause[]}
export type Issue={kind:'ERROR'|'COVERAGE'|'NOTICE';departmentId:number;department:string;message:string;startsAt:string;endsAt:string}
export type CalendarWeek={weekStart:string;revision:number;timeZone:string;entries:CalendarEntry[];issues:Issue[];dirtyDepartments:number[];budgetMinutes?:number|null;scheduledMinutes?:number}
export const days=['Monday','Tuesday','Wednesday','Thursday','Friday','Saturday','Sunday']
export function storeDate(value:string){return new Intl.DateTimeFormat('en-CA',{timeZone:'America/Los_Angeles',year:'numeric',month:'2-digit',day:'2-digit'}).format(new Date(value))}
export function storeTime(value:string){return new Intl.DateTimeFormat('en-GB',{timeZone:'America/Los_Angeles',hour:'2-digit',minute:'2-digit',hourCycle:'h23'}).format(new Date(value))}
export function friendlyTime(value:string){return new Intl.DateTimeFormat('en-US',{timeZone:'America/Los_Angeles',hour:'numeric',minute:'2-digit'}).format(new Date(value))}
export function weekStart(date:string){const value=new Date(`${date}T12:00:00`);value.setDate(value.getDate()-((value.getDay()+6)%7));return `${value.getFullYear()}-${String(value.getMonth()+1).padStart(2,'0')}-${String(value.getDate()).padStart(2,'0')}`}

export function workingHours(hours:StoreHours):StoreHours{return {...hours,opensAt:hours.staffStarts??hours.opensAt,closesAt:hours.staffEnds??hours.closesAt,closed:hours.staffClosed??hours.closed}}
