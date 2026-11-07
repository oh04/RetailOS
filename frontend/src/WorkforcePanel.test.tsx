import { expect,it,vi } from 'vitest'
import { render,screen,waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import WorkforcePanel from './WorkforcePanel'
import { apiJson } from './api'
vi.mock('./AttendancePanel',()=>({default:()=>null}))
vi.mock('./SchedulingCalendar',()=>({default:()=>null}))
vi.mock('./api',async original=>({...await original<typeof import('./api')>(),apiJson:vi.fn()}))
it('employees can clock in and see only their own scheduling controls',async()=>{
  let clocked=false
  vi.mocked(apiJson).mockImplementation(async(url,options)=>{
    if(String(url).endsWith('/clock-in')&&options?.method==='POST'){clocked=true;return{id:1,userId:2,clockIn:'2030-06-01T12:00:00Z',clockOut:null}}
    if(String(url).endsWith('/clock-window'))return {canClockIn:true,message:'You can clock in now',opensAt:'2030-06-01T11:55:00Z'}
    if(String(url).endsWith('/clock'))return clocked?[{id:1,userId:2,clockIn:'2030-06-01T12:00:00Z',clockOut:null}]:[]
    return null
  })
  render(<WorkforcePanel user={{id:2,email:'employee@example.test',role:'EMPLOYEE'}}/>)
  const user=userEvent.setup()
  await user.click(screen.getByRole('button',{name:'Clock in'}))
  await waitFor(()=>expect(screen.getByRole('button',{name:'Clock out'})).toBeInTheDocument())
  expect(screen.queryByText('Schedule a shift')).not.toBeInTheDocument()
  expect(screen.queryByText('Configure pay period')).not.toBeInTheDocument()
  expect(apiJson).toHaveBeenCalledWith('/api/workforce/clock-in',{method:'POST'})
})

it('bosses have no time clock and never request an hourly punch',async()=>{
 vi.mocked(apiJson).mockResolvedValue({anchorDate:'2030-06-01',lengthDays:14,timeZone:'America/Los_Angeles'})
 render(<WorkforcePanel user={{id:1,email:'boss@example.test',role:'BOSS'}}/>)
 await waitFor(()=>expect(apiJson).toHaveBeenCalledWith('/api/workforce/pay-period',expect.anything()))
 expect(screen.queryByRole('heading',{name:'Time clock'})).not.toBeInTheDocument()
 expect(screen.queryByRole('button',{name:'Clock in'})).not.toBeInTheDocument()
 expect(vi.mocked(apiJson).mock.calls.some(([url])=>String(url).endsWith('/clock'))).toBe(false)
})

it('keeps clock-in disabled before the posted shift window',async()=>{
 vi.mocked(apiJson).mockImplementation(async url=>String(url).endsWith('/clock')?[]:String(url).endsWith('/clock-window')?{canClockIn:false,message:'Clock-in opens 5 minutes before your posted shift',opensAt:'2030-06-01T15:55:00Z'}:null)
 render(<WorkforcePanel user={{id:2,email:'employee@example.test',role:'EMPLOYEE'}} working={false}/>)
 expect(await screen.findByText(/Clock-in opens 5 minutes/)).toBeInTheDocument()
 expect(screen.getByRole('button',{name:'Clock in'})).toBeDisabled()
 expect(screen.getByRole('button',{name:'Refresh clock-in availability'})).toBeEnabled()
})

it('attendance is a separate page without clock, calendar or hours sections',()=>{
 vi.mocked(apiJson).mockResolvedValue(null)
 render(<WorkforcePanel user={{id:1,email:'boss@example.test',role:'BOSS'}} page="attendance"/>)
 expect(screen.queryByRole('heading',{name:'Time clock'})).not.toBeInTheDocument()
 expect(screen.queryByRole('heading',{name:'Pay-period hours'})).not.toBeInTheDocument()
 expect(screen.queryByRole('button',{name:'Load hours'})).not.toBeInTheDocument()
})
