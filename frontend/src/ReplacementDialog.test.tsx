import {it,expect,vi} from 'vitest'
import {render,screen,waitFor} from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import ReplacementDialog from './ReplacementDialog'
import {apiJson} from './api'
vi.mock('./api',async original=>({...await original<typeof import('./api')>(),apiJson:vi.fn()}))
it('loads available people on opening and approves the selected replacement',async()=>{
 vi.mocked(apiJson).mockResolvedValueOnce([{userId:4,name:'Riley',trained:true,scheduledHours:12,desiredHours:24,explanation:'Available'}]).mockResolvedValue(undefined)
 vi.spyOn(window,'confirm').mockReturnValue(true)
 const onSaved=vi.fn().mockResolvedValue(undefined),onClose=vi.fn()
 render(<ReplacementDialog callout={{id:7,shiftId:1,userId:2,name:'Alex',departmentId:1,department:'Grocery',startsAt:'2030-06-03T09:00:00-07:00',endsAt:'2030-06-03T17:00:00-07:00',reason:'Car trouble',status:'OPEN'}} onClose={onClose} onSaved={onSaved}/>)
 expect(await screen.findByText('Riley')).toBeInTheDocument();expect(screen.getByText('Suggested')).toBeInTheDocument()
 await userEvent.setup().click(screen.getByRole('button',{name:'Assign replacement'}))
 await waitFor(()=>expect(onSaved).toHaveBeenCalledOnce())
 expect(apiJson).toHaveBeenCalledWith('/api/scheduling/callouts/7/replace',expect.objectContaining({method:'POST',body:'{"userId":4}'}));expect(onClose).toHaveBeenCalledOnce()
})
