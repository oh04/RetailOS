import {it,expect,vi} from 'vitest'
import {render,screen,fireEvent} from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import AccountSetup from './AccountSetup'
import {apiJson} from './api'
vi.mock('./api',async original=>({...await original<typeof import('./api')>(),apiJson:vi.fn()}))
it('requires contact information and saves account preferences before continuing',async()=>{
 const complete=vi.fn();vi.mocked(apiJson).mockResolvedValue({id:1,email:'alex@example.test',role:'EMPLOYEE',setupRequired:false})
 render(<AccountSetup user={{id:1,email:'pending',role:'EMPLOYEE',setupRequired:true}} onComplete={complete}/>);const user=userEvent.setup()
 for(const label of ['Full name','Email','Phone number','Birthday'])expect(screen.getByLabelText(label)).toBeRequired()
 await user.type(screen.getByLabelText('Full name'),'Alex Rivera');await user.type(screen.getByLabelText('Email'),'alex@example.test');await user.type(screen.getByLabelText('Phone number'),'4155550101');fireEvent.change(screen.getByLabelText('Birthday'),{target:{value:'1995-06-15'}});await user.selectOptions(screen.getByLabelText('Appearance'),'DARK');await user.click(screen.getByRole('button',{name:'Save and continue'}))
 expect(apiJson).toHaveBeenCalledWith('/api/account/onboarding',expect.objectContaining({body:expect.stringContaining('"theme":"DARK"')}));expect(complete).toHaveBeenCalledWith(expect.objectContaining({setupRequired:false}))
})
