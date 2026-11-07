import {expect,it,vi} from 'vitest'
import {render,screen} from '@testing-library/react'
import AvailabilityEditor from './AvailabilityEditor'
import type {Configuration,SchedulePerson} from './scheduling'
const person:SchedulePerson={id:3,name:'Alex',email:'alex@example.test',role:'EMPLOYEE',desiredHours:20,availability:[{dayOfWeek:1,startsAt:'09:00',endsAt:'17:00'}],unavailableDates:[],departmentIds:[1]}
const configuration:Configuration={timeZone:'America/Los_Angeles',departments:[{id:1,name:'Grocery',minimumStaff:1,managerId:2}],people:[person],storeHours:[]}
it('supervisors see availability and desired hours as read only',()=>{
 render(<AvailabilityEditor person={person} configuration={configuration} isBoss={true} isSelf={false} canVerifyPermit={true} onSaved={vi.fn()}/>)
 expect(screen.getByText('20 desired hours per week')).toBeInTheDocument()
 expect(screen.getByText('09:00–17:00')).toBeInTheDocument()
 expect(screen.queryByRole('button')).not.toBeInTheDocument()
 expect(screen.queryByRole('spinbutton')).not.toBeInTheDocument()
})
