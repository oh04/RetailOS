import { expect,it,vi } from 'vitest'
import { render,screen,waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import ExpirationReport from './ExpirationReport'
import { apiJson } from './api'
vi.mock('./api',async original=>({...await original<typeof import('./api')>(),apiJson:vi.fn()}))
it('edits the expiration for one batch inline',async()=>{
  const batch={id:4,productId:1,name:'Milk',section:'Dairy',floorQuantity:2,backroomQuantity:10,expirationDate:'2030-06-01',receivedAt:'2030-05-30T12:00:00Z'}
  vi.mocked(apiJson).mockResolvedValue([batch])
  render(<ExpirationReport canManage/> )
  const user=userEvent.setup()
  await user.click(screen.getByRole('button',{name:'Load expiration report'}))
  const field=await screen.findByLabelText('Expiration for batch 4')
  await user.clear(field);await user.type(field,'2030-06-05')
  await user.click(screen.getByRole('button',{name:'Save date'}))
  await waitFor(()=>expect(apiJson).toHaveBeenCalledWith('/api/inventory/batches/4/expiration',expect.objectContaining({method:'PATCH',body:'{"expirationDate":"2030-06-05"}'})))
})
