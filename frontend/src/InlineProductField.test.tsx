import { expect,it,vi } from 'vitest'
import { render,screen,waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import InlineProductField from './InlineProductField'
import { apiJson } from './api'
vi.mock('./api',async original=>({...await original<typeof import('./api')>(),apiJson:vi.fn()}))
const product={id:1,name:'Milk',quantity:2,category:'Dairy',expirationDate:null}
it('double-click edits only the chosen field and preserves corrections as corrections',async()=>{
 const saved=vi.fn();vi.mocked(apiJson).mockResolvedValue({...product,quantity:7})
 render(<InlineProductField product={product} field="quantity" label="on floor" canManage onSaved={saved}/>)
 const user=userEvent.setup();await user.dblClick(screen.getByRole('button',{name:'Adjust on floor for Milk'}))
 await user.clear(screen.getByLabelText('on floor'));await user.type(screen.getByLabelText('on floor'),'7');await user.click(screen.getByRole('button',{name:'Save'}))
 await waitFor(()=>expect(saved).toHaveBeenCalledWith({...product,quantity:7}))
 expect(apiJson).toHaveBeenCalledWith('/api/products/1/field',expect.objectContaining({method:'PATCH',body:JSON.stringify({field:'quantity',value:'7'})}))
})
it('does not expose editing to employees',()=>{
 render(<InlineProductField product={product} field="quantity" label="on floor" canManage={false} onSaved={vi.fn()}/>)
 expect(screen.queryByRole('button')).not.toBeInTheDocument()
})
