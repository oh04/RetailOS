import type { PageResponse } from './types'
type Metadata = Pick<PageResponse<unknown>, 'page' | 'totalPages' | 'totalItems'>
type Props = { data: Metadata | null; disabled: boolean; onPage: (page: number) => void; pageSize?: number; onSizeChange?: (size: number) => void }
export default function Pagination({ data, disabled, onPage, pageSize = 20, onSizeChange }: Props) {
  if(!data||(data.totalItems<=5&&data.totalPages<=1))return null
  return <div className="pagination">
    {onSizeChange&&data.totalItems>5&&<label>Items per page<select value={pageSize} disabled={disabled} onChange={event=>onSizeChange(Number(event.target.value))}>{[5,10,20,50,100].map(size=><option key={size}>{size}</option>)}</select></label>}
    {data.totalPages>1?<><button type="button" disabled={disabled||data.page===0} onClick={()=>onPage(data.page-1)}>Previous</button><button type="button" disabled={disabled||data.page+1>=data.totalPages} onClick={()=>onPage(data.page+1)}>Next</button><p>Page {data.page+1} of {data.totalPages} · {data.totalItems} results</p></>:<p>{data.totalItems} results</p>}
  </div>
}
