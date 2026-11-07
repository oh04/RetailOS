import {expect,it,vi} from 'vitest'
import {render,screen,waitFor} from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import TimeOffPanel from './TimeOffPanel'
import {apiJson} from './api'
vi.mock('./api',async original=>({...await original<typeof import('./api')>(),apiJson:vi.fn()}))
const request={id:1,userId:3,name:'Alex Demo',role:'EMPLOYEE',startsOn:'2030-06-03',endsOn:'2030-06-03',reason:'Family plans',status:'PENDING'}
it('requires a coverage review and acknowledgement before approval',async()=>{
 vi.mocked(apiJson).mockImplementation(async url=>String(url).endsWith('/impact')?{request,affectedShifts:1,gaps:[{schedule:'Posted',department:'Grocery',startsAt:'2030-06-03T16:00:00Z',endsAt:'2030-06-03T20:00:00Z',missing:1}],impactKey:'fresh-review'}:[request])
 render(<TimeOffPanel user={{id:2,email:'manager@example.test',role:'MANAGER'}} onChanged={vi.fn()}/>);const user=userEvent.setup()
 await user.click(await screen.findByText('Time off requests · pending requests'))
 await user.click(screen.getByRole('button',{name:'Review coverage'}))
 expect(await screen.findByText(/Approving this absence reduces coverage/)).toBeInTheDocument()
 expect(screen.getByRole('button',{name:'Approve time off'})).toBeDisabled()
 await user.click(screen.getByRole('checkbox',{name:/I reviewed these gaps/}))
 await user.click(screen.getByRole('button',{name:'Approve time off'}))
 await waitFor(()=>expect(apiJson).toHaveBeenCalledWith('/api/scheduling/time-off/1/decision',expect.objectContaining({body:JSON.stringify({approve:true,impactKey:'fresh-review',acknowledgeCoverage:true})})))
})
it('workers can cancel their pending requests but cannot approve them',async()=>{
 vi.mocked(apiJson).mockResolvedValue([request])
 render(<TimeOffPanel user={{id:3,email:'alex@example.test',role:'EMPLOYEE'}} onChanged={vi.fn()}/>);const user=userEvent.setup()
 await user.click(await screen.findByText('Time off requests · pending requests'))
 expect(screen.getByRole('button',{name:'Cancel request'})).toBeInTheDocument()
 expect(screen.queryByRole('button',{name:'Review coverage'})).not.toBeInTheDocument()
})
