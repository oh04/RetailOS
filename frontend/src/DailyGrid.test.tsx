import { expect,it,vi } from 'vitest'
import { render,screen,fireEvent } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import DailyGrid from './DailyGrid'
import type { CalendarWeek,Configuration } from './scheduling'
import { apiJson } from './api'
vi.mock('./api',async original=>({...await original<typeof import('./api')>(),apiJson:vi.fn()}))
const config:Configuration={timeZone:'America/Los_Angeles',departments:[{id:1,name:'Grocery',minimumStaff:1,managerId:1}],people:[{id:2,name:'Alex',email:'alex@example.test',role:'EMPLOYEE',desiredHours:20,departmentIds:[1],availability:[{dayOfWeek:1,startsAt:'08:00',endsAt:'18:00'}],unavailableDates:[]}],storeHours:Array.from({length:7},(_,i)=>({dayOfWeek:i+1,opensAt:'09:00',closesAt:'17:00',closed:false}))}
const data:CalendarWeek={weekStart:'2030-06-03',revision:1,timeZone:'America/Los_Angeles',dirtyDepartments:[1],issues:[],entries:[{id:1,shiftId:null,userId:2,name:'Alex',role:'EMPLOYEE',departmentId:1,department:'Grocery',startsAt:'2030-06-03T09:00:00-07:00',endsAt:'2030-06-03T17:00:00-07:00',note:'',published:false,editable:true,calledOut:false,breaks:[{kind:'MEAL',startsAt:'2030-06-03T12:00:00-07:00',endsAt:'2030-06-03T12:30:00-07:00'}]}]}
it('drills into people, returns to overview, and prints',async()=>{
 vi.mocked(apiJson).mockResolvedValue([{userId:2,clockedIn:true,lastClockIn:null,lastClockOut:null,workedHours:10,projectedHours:24}])
 const print=vi.spyOn(window,'print').mockImplementation(()=>{})
 render(<DailyGrid data={data} configuration={config} departments={config.departments} date="2030-06-03" busy={false} calloutNotes={{}} onEdit={vi.fn()}/>)
 expect(await screen.findByText('Clocked in')).toBeInTheDocument()
 expect(screen.getByText('24.0 h')).toBeInTheDocument()
 expect(screen.queryByRole('img',{name:'Alex: Available 08:00–18:00'})).not.toBeInTheDocument()
 expect(screen.queryByLabelText('Alex availability and shifts')).not.toBeInTheDocument()
 expect(screen.queryByRole('img',{name:'Grocery coverage'})).not.toBeInTheDocument()
 expect(screen.getAllByText('9a–5p').length).toBeGreaterThan(0)
 expect(screen.queryByRole('button',{name:'Adjust shift'})).not.toBeInTheDocument()
 const user=userEvent.setup();await user.click(screen.getByRole('button',{name:'Alex'}))
 expect(screen.getByRole('img',{name:'Alex: Available 08:00–18:00'})).toBeInTheDocument()
 expect(screen.queryByRole('img',{name:'Grocery coverage'})).not.toBeInTheDocument()
 await user.hover(screen.getByRole('img',{name:'Alex: Available 08:00–18:00'}))
 expect(screen.getByRole('tooltip')).toHaveTextContent('Available 08:00–18:00')
 await user.unhover(screen.getByRole('img',{name:'Alex: Available 08:00–18:00'}))
 await user.hover(screen.getByRole('button',{name:'Shift 9:00 AM–5:00 PM'}))
 expect(screen.getByRole('tooltip')).toHaveTextContent(/^Shift 9:00 AM–5:00 PM$/)
 fireEvent.mouseMove(screen.getByRole('button',{name:'Shift 9:00 AM–5:00 PM'}),{clientX:100,clientY:120})
 expect(screen.getByRole('tooltip')).toHaveStyle({left:'114px',top:'134px'})
 fireEvent.mouseMove(screen.getByRole('button',{name:'Shift 9:00 AM–5:00 PM'}),{clientX:180,clientY:200})
 expect(screen.getByRole('tooltip')).toHaveStyle({left:'194px',top:'214px'})
 await user.hover(screen.getByRole('img',{name:'Lunch 12:00 PM–12:30 PM'}))
 expect(screen.getByRole('tooltip')).toHaveTextContent(/^Lunch 12:00 PM–12:30 PM$/)
 await user.unhover(screen.getByRole('img',{name:'Lunch 12:00 PM–12:30 PM'}))
 await user.unhover(screen.getByRole('button',{name:'Shift 9:00 AM–5:00 PM'}))
 expect(screen.queryByRole('tooltip')).not.toBeInTheDocument()
 fireEvent.focus(screen.getByRole('img',{name:'Alex: Available 08:00–18:00'}))
 expect(screen.getByRole('tooltip')).toHaveTextContent('Available 08:00–18:00')
 fireEvent.keyDown(screen.getByRole('img',{name:'Alex: Available 08:00–18:00'}),{key:'Escape'})
 expect(screen.queryByRole('tooltip')).not.toBeInTheDocument()
 await user.click(screen.getByRole('button',{name:'← Back'}));await user.click(screen.getByRole('button',{name:'← Back'}))
 expect(screen.getByRole('heading',{name:/All departments/})).toBeInTheDocument()
 await user.click(screen.getByRole('button',{name:'Print daily grid'}));expect(print).toHaveBeenCalledOnce()
})
it('shows callouts with a direct replacement action',async()=>{
 vi.mocked(apiJson).mockResolvedValue([])
 const onReplace=vi.fn(),callout={id:7,shiftId:1,userId:2,name:'Alex',departmentId:1,department:'Grocery',startsAt:'2030-06-03T09:00:00-07:00',endsAt:'2030-06-03T17:00:00-07:00',reason:'Car trouble',status:'OPEN'}
 render(<DailyGrid data={{...data,entries:[]}} configuration={config} departments={config.departments} date="2030-06-03" busy={false} calloutNotes={{}} callouts={[callout]} onReplace={onReplace} canReplace={()=>true} onEdit={vi.fn()}/>)
 expect(screen.getByText(/Called out · Alex · Grocery/)).toBeInTheDocument()
 await userEvent.setup().click(screen.getByRole('button',{name:'Find replacement'}))
 expect(onReplace).toHaveBeenCalledWith(callout)
})
