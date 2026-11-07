import {expect,it,vi} from 'vitest'
import {render,screen,waitFor} from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import AttendancePanel from './AttendancePanel'
import {apiJson} from './api'
vi.mock('./api',async original=>({...await original<typeof import('./api')>(),apiJson:vi.fn()}))
it('loads an individual attendance report with late arrival and early departure',async()=>{
 const person={id:3,displayName:'Alex Demo',email:'alex@example.test',role:'EMPLOYEE',active:true}
 vi.mocked(apiJson).mockImplementation(async url=>String(url).endsWith('/people')?[person]:{person,from:'2030-06-01',through:'2030-06-30',timeZone:'America/Los_Angeles',asOf:'2030-07-01T00:00:00Z',summary:{shifts:1,lateArrivals:1,earlyOuts:1,lateOuts:0,missedShifts:0,missingClockOuts:0,unlinkedPunches:0},rows:[{shiftId:7,scheduledStart:'2030-06-03T16:00:00Z',scheduledEnd:'2030-06-04T00:30:00Z',department:'Grocery',clockIn:'2030-06-03T16:06:00Z',clockOut:'2030-06-04T00:28:00Z',status:'WORKED',arrival:'LATE',departure:'EARLY',arrivalSeconds:360,departureSeconds:-120,workedSeconds:30120,punches:[{id:1,clockIn:'2030-06-03T16:06:00Z',clockOut:'2030-06-04T00:28:00Z',supervisorOut:true}],note:''}]})
 render(<AttendancePanel/>);const user=userEvent.setup()
 await user.selectOptions(await screen.findByLabelText('Person'),'3')
 await user.click(screen.getByRole('button',{name:'View attendance'}))
 expect(await screen.findByText('Late · 6m')).toBeInTheDocument()
 expect(screen.getByText('Early · 2m')).toBeInTheDocument()
 expect(screen.getByText('Includes a supervisor clock-out')).toBeInTheDocument()
 await waitFor(()=>expect(vi.mocked(apiJson).mock.calls.some(([url])=>String(url).includes('/attendance?userId=3&'))).toBe(true))
})
