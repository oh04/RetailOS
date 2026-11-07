import {it,expect,vi} from 'vitest'
import {render,screen,waitFor} from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import ShiftEditor from './ShiftEditor'
import {apiJson} from './api'
import type {Configuration} from './scheduling'
vi.mock('./api',async original=>({...await original<typeof import('./api')>(),apiJson:vi.fn()}))
const configuration:Configuration={timeZone:'America/Los_Angeles',departments:[{id:1,name:'Dairy',managerId:2,minimumStaff:1}],storeHours:[],people:[{id:3,name:'Alex',email:'alex@example.test',role:'EMPLOYEE',desiredHours:20,departmentIds:[],availability:[],unavailableDates:[]}]}
it('finds coverage and requires acknowledgement for untrained assignments',async()=>{
 vi.mocked(apiJson).mockImplementation(async url=>String(url).endsWith('/coverage-candidates')?[{userId:3,name:'Alex',trained:false,scheduledHours:12,desiredHours:20}]:[])
 const onSaved=vi.fn();render(<ShiftEditor edit={{entry:null,date:'2030-06-03',find:true}} configuration={configuration} user={{id:2,email:'manager',role:'MANAGER'}} revision={0} onClose={vi.fn()} onSaved={onSaved}/>);const user=userEvent.setup()
 await user.click(screen.getByRole('button',{name:'Find available people'}))
 await user.click(await screen.findByRole('button',{name:/Alex.*Training not recorded/}))
 expect(screen.getByRole('button',{name:'Save draft'})).toBeDisabled()
 await user.click(screen.getByRole('checkbox',{name:/Training is not recorded/}))
 await user.click(screen.getByRole('button',{name:'Save draft'}))
 await waitFor(()=>expect(onSaved).toHaveBeenCalled())
 expect(apiJson).toHaveBeenCalledWith('/api/scheduling/entries',expect.objectContaining({body:expect.stringContaining('"departmentId":1')}))
 expect(apiJson).not.toHaveBeenCalledWith('/api/scheduling/publish',expect.anything())
})
it('invalidates search results when the requested time changes',async()=>{
 vi.mocked(apiJson).mockImplementation(async url=>String(url).endsWith('/coverage-candidates')?[{userId:3,name:'Alex',trained:true,scheduledHours:12,desiredHours:20}]:[])
 render(<ShiftEditor edit={{entry:null,date:'2030-06-03'}} configuration={configuration} user={{id:2,email:'manager',role:'MANAGER'}} revision={0} onClose={vi.fn()} onSaved={vi.fn()}/>);const user=userEvent.setup()
 await user.click(screen.getByRole('button',{name:'Find available people'}));expect(await screen.findByText('1 available person')).toBeInTheDocument()
 await user.clear(screen.getByLabelText('End'));expect(screen.queryByText('1 available person')).not.toBeInTheDocument()
})
