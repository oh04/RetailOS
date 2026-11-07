import {expect,it,vi} from 'vitest'
import {render,screen,waitFor} from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import WorkAccess from './WorkAccess'
import {apiJson} from './api'
vi.mock('./api',async original=>({...await original<typeof import('./api')>(),apiJson:vi.fn()}))
vi.mock('./Workspace',()=>({default:()=> <h2>Store operations</h2>}))
vi.mock('./SettingsPanel',()=>({default:()=> <h2>Personal settings</h2>}))
let working=false
vi.mock('./WorkforcePanel',()=>({default:({working:atWork}:{working:boolean})=><div>Personal schedule <span>{String(atWork)}</span><button onClick={()=>{working=true;window.dispatchEvent(new Event('retailos:work-access-changed'))}}>Clock in</button></div>}))
it('off-duty managers only mount their personal workspace and clocking out removes operational screens',async()=>{
 working=false;vi.mocked(apiJson).mockImplementation(async()=>({working,clockedIn:working,salaried:false,role:'MANAGER'}))
 render(<WorkAccess user={{id:2,email:'manager@example.test',role:'MANAGER'}}/>);const user=userEvent.setup()
 expect(await screen.findByText('Off duty')).toBeInTheDocument()
 expect(screen.queryByText('Store operations')).not.toBeInTheDocument()
 expect(vi.mocked(apiJson).mock.calls.every(([url])=>url==='/api/workforce/access')).toBe(true)
 await user.click(screen.getByRole('button',{name:'Clock in'}))
 expect(await screen.findByText('Store operations')).toBeInTheDocument()
 working=false;window.dispatchEvent(new Event('retailos:work-access-changed'))
 await waitFor(()=>expect(screen.queryByText('Store operations')).not.toBeInTheDocument())
 expect(await screen.findByText('Off duty')).toBeInTheDocument()
})
it('bosses enter operations without clocking in',async()=>{
 vi.mocked(apiJson).mockResolvedValue({working:true,clockedIn:false,salaried:true,role:'BOSS'})
 render(<WorkAccess user={{id:1,email:'boss@example.test',role:'BOSS'}}/>)
 expect(await screen.findByText('Store operations')).toBeInTheDocument()
 expect(screen.queryByText('Clock in')).not.toBeInTheDocument()
})
