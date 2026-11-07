import { expect,it,vi } from 'vitest'
import { render,screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import UsersPanel from './UsersPanel'
import { apiJson } from './api'
vi.mock('./api',async original=>({...await original<typeof import('./api')>(),apiJson:vi.fn()}))
it('managers see contact details but cannot edit other managers or promote people',async()=>{
  vi.mocked(apiJson).mockResolvedValue({items:[{id:1,email:'manager@example.test',displayName:'Manager Demo',phone:'(555)-010-1234',role:'MANAGER',active:true},{id:2,email:'worker@example.test',displayName:'Worker Demo',phone:'(555)-010-1235',role:'EMPLOYEE',active:true}],page:0,size:20,totalItems:2,totalPages:1})
  render(<UsersPanel/> )
  await userEvent.setup().click(screen.getByRole('button',{name:'Load people'}))
  expect(await screen.findByText('Manager Demo')).toBeInTheDocument()
  expect(screen.getByText('(555)-010-1234')).toBeInTheDocument()
  expect(screen.queryByRole('button',{name:'Edit person'})).not.toBeInTheDocument()
  expect(screen.queryByLabelText('Role for manager@example.test')).not.toBeInTheDocument()
  expect(screen.queryByRole('button',{name:'Delete account'})).not.toBeInTheDocument()
})
it('boss creates a pending user and receives the one-time activation code',async()=>{
 vi.mocked(apiJson).mockImplementation(async url=>String(url).endsWith('/provision')?{employeeId:'0000002',activationCode:'OneTimeOnly',expiresAt:'2030-06-10T12:00:00Z'}:{items:[],page:0,size:20,totalItems:0,totalPages:0})
 render(<UsersPanel isBoss/>);const user=userEvent.setup();await user.click(screen.getByText('Create new user'));await user.type(screen.getByLabelText('Name'),'Alex Rivera');await user.click(screen.getByRole('button',{name:'Create user'}))
 expect(await screen.findByText('0000002')).toBeInTheDocument();expect(screen.getByText('OneTimeOnly')).toBeInTheDocument();await user.click(screen.getByRole('button',{name:'Dismiss code'}));expect(screen.queryByText('OneTimeOnly')).not.toBeInTheDocument()
})
