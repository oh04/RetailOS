import { expect,it,vi } from 'vitest'
import { render,screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import CoverageBoard from './CoverageBoard'
import type { CalendarWeek,Configuration } from './scheduling'
const configuration:Configuration={timeZone:'America/Los_Angeles',departments:[{id:1,name:'Grocery',minimumStaff:2,managerId:1}],people:[],storeHours:Array.from({length:7},(_,i)=>({dayOfWeek:i+1,opensAt:'09:00',closesAt:'17:00',closed:false}))}
const data:CalendarWeek={weekStart:'2030-06-03',revision:1,timeZone:'America/Los_Angeles',dirtyDepartments:[1],issues:[],entries:[{id:1,shiftId:null,userId:2,name:'Alex',role:'EMPLOYEE',departmentId:1,department:'Grocery',startsAt:'2030-06-03T09:00:00-07:00',endsAt:'2030-06-03T17:00:00-07:00',note:'',published:false,editable:true,calledOut:false,breaks:[]}]}
it('shows missing coverage without inspecting employee times',async()=>{
  const edit=vi.fn(),add=vi.fn()
  render(<CoverageBoard data={data} configuration={configuration} departments={configuration.departments} onEdit={edit} onAdd={add} busy={false}/>)
  expect(screen.getByRole('button',{name:'Grocery, Monday 2030-06-03: 8h below minimum'})).toBeInTheDocument()
  expect(screen.getByRole('img',{name:'Grocery: 8h below minimum'})).toBeInTheDocument()
  await userEvent.setup().click(screen.getByRole('button',{name:'9a: 1 working, 1 missing'}))
  expect(add).toHaveBeenCalledWith({date:'2030-06-03',departmentId:1,startsAt:'09:00',endsAt:'13:00'})
})
