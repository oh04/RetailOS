import {expect,it,vi} from 'vitest'
import {render,screen} from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import Pagination from './Pagination'
it('hides pagination before loading and for small result sets',()=>{
 const props={disabled:false,onPage:vi.fn(),onSizeChange:vi.fn()};const {rerender}=render(<Pagination {...props} data={null}/>)
 expect(screen.queryByLabelText('Items per page')).not.toBeInTheDocument()
 rerender(<Pagination {...props} data={{page:0,totalPages:1,totalItems:5}}/>)
 expect(screen.queryByLabelText('Items per page')).not.toBeInTheDocument()
 expect(screen.queryByRole('button',{name:'Next'})).not.toBeInTheDocument()
})
it('shows page size for larger results and navigation only when needed',async()=>{
 const onPage=vi.fn(),props={disabled:false,onPage,onSizeChange:vi.fn()};const {rerender}=render(<Pagination {...props} data={{page:0,totalPages:1,totalItems:12}}/>)
 expect(screen.getByLabelText('Items per page')).toBeInTheDocument();expect(screen.queryByRole('button',{name:'Next'})).not.toBeInTheDocument()
 rerender(<Pagination {...props} data={{page:0,totalPages:3,totalItems:12}} pageSize={5}/>)
 await userEvent.setup().click(screen.getByRole('button',{name:'Next'}));expect(onPage).toHaveBeenCalledWith(1)
})
