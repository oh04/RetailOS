import { expect,it,vi } from 'vitest'
import { render,screen,waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import SchedulingCalendar from './SchedulingCalendar'
import { apiJson } from './api'
import { weekStart,storeDate } from './scheduling'
vi.mock('./api',async original=>({...await original<typeof import('./api')>(),apiJson:vi.fn()}))
const week=weekStart(storeDate(new Date().toISOString()))
const configuration={timeZone:'America/Los_Angeles',departments:[{id:1,name:'Grocery',minimumStaff:1,managerId:2}],storeHours:Array.from({length:7},(_,i)=>({dayOfWeek:i+1,opensAt:'09:00',closesAt:'21:00',closed:false})),people:[{id:3,name:'Alex Demo',email:'alex@example.test',role:'EMPLOYEE',desiredHours:20,departmentIds:[1],availability:[],unavailableDates:[]}]}
const empty={weekStart:week,revision:0,timeZone:'America/Los_Angeles',entries:[],issues:[],dirtyDepartments:[]}
it('generation is a draft and publishing requires a separate approval',async()=>{
  vi.mocked(apiJson).mockImplementation(async(url,options)=>{
    if(String(url).endsWith('/configuration'))return configuration
    if(String(url).includes('/week?')||String(url).endsWith('/prepare'))return empty
    if(String(url).endsWith('/generate')&&options?.method==='POST')return {...empty,revision:1,dirtyDepartments:[1]}
    if(String(url).endsWith('/publish'))return {...empty,revision:2}
    return []
  })
  vi.spyOn(window,'confirm').mockReturnValue(true)
  render(<SchedulingCalendar user={{id:2,email:'manager@example.test',role:'MANAGER'}}/>)
  const user=userEvent.setup()
  await waitFor(()=>expect(screen.getByRole('button',{name:'Generate draft'})).toBeEnabled())
  await user.click(screen.getByRole('button',{name:'Generate draft'}))
  expect(await screen.findByRole('status')).toHaveTextContent('Draft generated')
  expect(vi.mocked(apiJson).mock.calls.some(([url])=>String(url).endsWith('/publish'))).toBe(false)
  await user.click(screen.getByRole('button',{name:'Approve & post'}))
  await waitFor(()=>expect(apiJson).toHaveBeenCalledWith('/api/scheduling/publish',expect.objectContaining({method:'POST'})))
})
it('workers have availability controls but no generator or publish buttons',async()=>{
  vi.mocked(apiJson).mockImplementation(async url=>String(url).endsWith('/configuration')?configuration:(String(url).includes('/week?')||String(url).endsWith('/prepare'))?empty:[])
  render(<SchedulingCalendar user={{id:3,email:'alex@example.test',role:'EMPLOYEE'}}/>)
  expect(await screen.findByRole('button',{name:'My availability & desired hours'})).toBeInTheDocument()
  expect(screen.queryByRole('button',{name:'Generate draft'})).not.toBeInTheDocument()
  expect(screen.queryByRole('button',{name:'Approve & post'})).not.toBeInTheDocument()
  await userEvent.setup().click(screen.getByRole('button',{name:'My availability & desired hours'}))
  expect(screen.getByLabelText('Desired hours per week')).toHaveValue(20)
})

it('selecting a person and a day opens their shift editor',async()=>{
  vi.mocked(apiJson).mockImplementation(async url=>String(url).endsWith('/configuration')?configuration:(String(url).includes('/week?')||String(url).endsWith('/prepare'))?empty:[])
  render(<SchedulingCalendar user={{id:2,email:'manager@example.test',role:'MANAGER'}}/>)
  const user=userEvent.setup()
  await user.selectOptions(await screen.findByLabelText('Person'),'3')
  await user.click(screen.getByRole('button',{name:'Next week →'}))
  await waitFor(()=>expect(screen.getByRole('button',{name:'Generate draft'})).toBeEnabled())
  const add=screen.getAllByRole('button',{name:/Add shift on/})[0]
  await user.click(add)
  expect(await screen.findByRole('dialog')).toHaveTextContent('Add shift')
  expect(screen.getAllByLabelText('Person').at(-1)).toHaveValue('3')
})

it('daily grid shows the callout note without opening individual shifts',async()=>{
 const note={id:1,shiftId:10,userId:3,name:'Alex Demo',departmentId:1,department:'Grocery',startsAt:`${week}T16:00:00Z`,endsAt:`${week}T20:00:00Z`,reason:'Car trouble',status:'OPEN'}
 vi.mocked(apiJson).mockImplementation(async url=>String(url).endsWith('/configuration')?configuration:(String(url).includes('/week?')||String(url).endsWith('/prepare'))?empty:String(url).endsWith('/callouts')?[note]:[])
 render(<SchedulingCalendar user={{id:2,email:'manager@example.test',role:'MANAGER'}}/>);const user=userEvent.setup()
 await user.click(await screen.findByRole('button',{name:'Daily grid'}))
 const day=screen.getByLabelText('Day');await user.clear(day);await user.type(day,week)
 expect(await screen.findByText(/Called out · Alex Demo · Grocery/)).toBeInTheDocument()
 expect(screen.getAllByText(/Car trouble/).length).toBeGreaterThan(0)
})
