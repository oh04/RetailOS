import {expect,it,vi} from 'vitest'
import {render,screen,fireEvent,waitFor} from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import SchedulingSettings from './SchedulingSettings'
import {apiJson} from './api'
vi.mock('./api',async original=>({...await original<typeof import('./api')>(),apiJson:vi.fn()}))
it('saves staff arrival and departure separately from customer hours',async()=>{
 vi.mocked(apiJson).mockResolvedValue([])
 const hours=Array.from({length:7},(_,i)=>({dayOfWeek:i+1,opensAt:'09:00',closesAt:'21:00',closed:false,staffStarts:'09:00',staffEnds:'21:00',staffClosed:false}))
 render(<SchedulingSettings configuration={{timeZone:'America/Los_Angeles',departments:[],people:[],storeHours:hours}} onSaved={vi.fn()}/>)
 fireEvent.change(screen.getByLabelText('Monday earliest staff arrival'),{target:{value:'07:00'}})
 fireEvent.change(screen.getByLabelText('Monday latest staff departure'),{target:{value:'23:00'}})
 await userEvent.setup().click(screen.getByRole('button',{name:'Save store hours'}))
 await waitFor(()=>expect(apiJson).toHaveBeenCalledWith('/api/scheduling/store-hours',expect.objectContaining({method:'PUT',body:expect.stringContaining('"staffStarts":"07:00"')})))
 const body=JSON.parse(String(vi.mocked(apiJson).mock.calls[0][1]?.body))
 expect(body[0]).toMatchObject({opensAt:'09:00',closesAt:'21:00',staffStarts:'07:00',staffEnds:'23:00'})
})
