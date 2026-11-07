import { expect,it,vi } from 'vitest'
import { render,screen,waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import BackroomPanel from './BackroomPanel'
import { apiJson } from './api'
vi.mock('./api',async original=>({...await original<typeof import('./api')>(),apiJson:vi.fn()}))
it('reserves first and moves stock only after shelf placement is confirmed',async()=>{
  const item={productId:1,name:'Milk',section:'Dairy',floorQuantity:2,floorCapacity:20,backroomQuantity:30,alertAt:4,alertPercent:20,pullQuantity:18,price:3.49}
  const transfer={id:9,productId:1,name:'Milk',quantity:18,completedQuantity:0,actorId:2,actorEmail:'worker@example.test',status:'STARTED',startedAt:'2030-06-01T12:00:00Z'}
  let started=false,complete=false
  vi.mocked(apiJson).mockImplementation(async(url,options)=>{
    if(options?.method==='POST'){if(String(url).endsWith('/complete')){complete=true;return{...transfer,status:'COMPLETED',completedQuantity:18}}started=true;return transfer}
    return String(url).endsWith('/priorities')?(started?[]:[item]):started&&!complete?[transfer]:[]
  })
  const changed=vi.fn(),user=userEvent.setup()
  render(<BackroomPanel refreshVersion={0} onChanged={changed}/> )
  await user.click(await screen.findByRole('button',{name:'Start pull · 18 units'}))
  await waitFor(()=>expect(changed).toHaveBeenCalledTimes(1))
  expect(apiJson).toHaveBeenCalledWith('/api/backroom/priorities/1/pull',expect.objectContaining({method:'POST'}))
  expect(screen.getByRole('status')).toHaveTextContent('reserved 18 units')
  await user.click(await screen.findByRole('button',{name:'Placed on shelf'}))
  await waitFor(()=>expect(changed).toHaveBeenCalledTimes(2))
  expect(apiJson).toHaveBeenCalledWith('/api/backroom/pulls/9/complete',expect.objectContaining({body:'{"quantity":18}'}))
  expect(screen.getByRole('status')).toHaveTextContent('placement confirmed')
})
