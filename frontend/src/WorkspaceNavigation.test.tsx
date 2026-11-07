import {useState} from 'react'
import {expect,it} from 'vitest'
import {render,screen,within} from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import WorkspaceNavigation from './WorkspaceNavigation'
const groups=[{id:'inventory',label:'Inventory',items:[{id:'products',label:'Products'},{id:'overview',label:'Overview'}]},{id:'team',label:'Team',items:[{id:'scheduler',label:'Scheduler'},{id:'daily',label:'Daily grid'},{id:'attendance',label:'Attendance'}]}]
function Harness(){const [value,setValue]=useState('products');return <WorkspaceNavigation groups={groups} value={value} onChange={setValue}/>}
it('hover reveals shortcuts without changing the selected page',async()=>{
 render(<Harness/>);const user=userEvent.setup()
 await user.hover(within(screen.getByRole('navigation',{name:'Workspace'})).getByRole('button',{name:'Team'}))
 expect(screen.getByRole('button',{name:'Attendance'})).toBeInTheDocument()
 expect(screen.getByRole('navigation',{name:'Inventory sections'})).toBeInTheDocument()
 await user.click(screen.getByRole('button',{name:'Attendance'}))
 expect(within(screen.getByRole('navigation',{name:'Team sections'})).getByRole('button',{name:'Attendance'})).toHaveAttribute('aria-current','page')
 expect(screen.queryByLabelText('Team shortcuts')).not.toBeInTheDocument()
})
it('clicking a main tab opens its first page and leaves subtabs visible',async()=>{
 render(<Harness/>);await userEvent.setup().click(within(screen.getByRole('navigation',{name:'Workspace'})).getByRole('button',{name:'Team'}))
 const sections=screen.getByRole('navigation',{name:'Team sections'})
 expect(within(sections).getByRole('button',{name:'Scheduler'})).toHaveAttribute('aria-current','page')
 expect(within(sections).getByRole('button',{name:'Daily grid'})).toBeInTheDocument()
})
