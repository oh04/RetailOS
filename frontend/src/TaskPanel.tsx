import DownloadLink from './DownloadLink'
import RefreshButton from './RefreshButton'
import { useCallback, useEffect, useRef, useState } from 'react'
import type { PageResponse, Task, TaskPriority, TaskStatus, UserResponse } from './types'
import { apiJson, errorMessage } from './api'
import { today } from './dates'
import { queryString, usePagedResource } from './usePagedResource'
import Pagination from './Pagination'

type Props = { canManage: boolean; onChanged: () => void; preset?: { status: string; revision: number } | null }
const priorities: TaskPriority[] = ['LOW', 'MEDIUM', 'HIGH']
export default function TaskPanel({ canManage, onChanged, preset }: Props) {
  const results = usePagedResource<Task>('/api/tasks/page')
  const [title, setTitle] = useState('')
  const [dueDate, setDueDate] = useState('')
  const [priority, setPriority] = useState<TaskPriority>('MEDIUM')
  const [assigneeId, setAssigneeId] = useState('')
  const [editingId, setEditingId] = useState<number | null>(null)
  const [statusFilter, setStatusFilter] = useState('')
  const [priorityFilter, setPriorityFilter] = useState('')
  const [assigneeFilter, setAssigneeFilter] = useState('')
  const [employees, setEmployees] = useState<(UserResponse & {displayName?:string})[]>([])
  const [employeeError, setEmployeeError] = useState('')
  const [employeeLoading, setEmployeeLoading] = useState(false)
  const employeeRequest = useRef<AbortController | null>(null)
  const [saving, setSaving] = useState(false)
  const [mutationError, setMutationError] = useState('')
  const [message, setMessage] = useState('')
  const busy = results.loading || saving

  const loadEmployees = useCallback(async () => {
    if (!canManage) return
    employeeRequest.current?.abort()
    const request = new AbortController()
    employeeRequest.current = request
    setEmployeeLoading(true); setEmployeeError('')
    try {
      const all: UserResponse[] = []
      let page = 0
      let totalPages = 1
      while (page < totalPages) {
        const response = await apiJson<PageResponse<UserResponse>>(`/api/users?role=EMPLOYEE&size=100&page=${page}`, { signal: request.signal })
        all.push(...response.items); totalPages = response.totalPages; page += 1
      }
      if (!request.signal.aborted) setEmployees(all)
    } catch (error) { if (!request.signal.aborted) setEmployeeError(errorMessage(error)) }
    finally { if (!request.signal.aborted) setEmployeeLoading(false) }
  }, [canManage])

  useEffect(() => {
    // Fetch manager-only assignment choices when the account changes.
    // eslint-disable-next-line react-hooks/set-state-in-effect
    void loadEmployees()
    return () => employeeRequest.current?.abort()
  }, [loadEmployees])

  const loadTasks = results.load
  useEffect(() => {
    if (!preset) return
    const filters: Record<string,string> = preset.status === 'overdue' ? { before: today() } : ['TODO','IN_PROGRESS','DONE'].includes(preset.status) ? { status: preset.status } : {}
    // Navigate from summary cards using the same server filters as the task list.
    void loadTasks(0, filters)
  }, [preset, loadTasks])

  function resetForm() { setEditingId(null); setTitle(''); setDueDate(''); setPriority('MEDIUM'); setAssigneeId('') }
  function editTask(task: Task) {
    setEditingId(task.id); setTitle(task.title); setDueDate(task.dueDate ?? ''); setPriority(task.priority)
    setMutationError(''); setMessage('')
  }
  async function saveTask() {
    if (!canManage) return
    setSaving(true); setMutationError(''); setMessage('')
    try {
      const payload = { title: title.trim(), dueDate: dueDate || null, priority,
        ...(editingId === null ? { assigneeId: assigneeId === '' ? null : Number(assigneeId) } : {}) }
      await apiJson<Task>(editingId === null ? '/api/tasks' : `/api/tasks/${editingId}`, {
        method: editingId === null ? 'POST' : 'PUT', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(payload),
      })
      setMessage(editingId === null ? 'Task created successfully.' : 'Task updated successfully.')
      resetForm(); onChanged(); await results.refresh()
    } catch (error) { setMutationError(errorMessage(error)) }
    finally { setSaving(false) }
  }
  async function changeTask(task: Task, kind: 'status' | 'assignment', value: TaskStatus | string) {
    setSaving(true); setMutationError(''); setMessage('')
    try {
      const payload = kind === 'status' ? { status: value } : { assigneeId: value === '' ? null : Number(value) }
      await apiJson<Task>(`/api/tasks/${task.id}/${kind}`, {
        method: 'PATCH', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(payload),
      })
      setMessage(kind === 'status' ? 'Task status updated.' : 'Task assignment updated.')
      onChanged(); await results.refresh()
    } catch (error) { setMutationError(errorMessage(error)) }
    finally { setSaving(false) }
  }
  async function deleteTask(task: Task) {
    if (!canManage || !window.confirm(`Delete task "${task.title}"? This cannot be undone.`)) return
    setSaving(true); setMutationError(''); setMessage('')
    try {
      await apiJson<void>(`/api/tasks/${task.id}`, { method: 'DELETE' })
      if (editingId === task.id) resetForm()
      setMessage('Task deleted successfully.'); onChanged(); await results.refresh()
    } catch (error) { setMutationError(errorMessage(error)) }
    finally { setSaving(false) }
  }
  function employeeOptions(current: number | null) {
    return <>
      <option value="">Unassigned</option>
      {current !== null && !employees.some(employee => employee.id === current) && <option value={current}>Employee #{current}</option>}
      {employees.map(employee => <option key={employee.id} value={employee.id}>{employee.displayName || employee.email}</option>)}
    </>
  }
  const exportQuery = queryString(results.appliedFilters)

  return (
    <section aria-labelledby="tasks-heading">
      <h2 id="tasks-heading">Tasks</h2>


      {canManage && <>
        <details className="entry-form" open={editingId !== null ? true : undefined}><summary>{editingId === null ? 'Add a task' : 'Edit task'}</summary><form className="product-form" onSubmit={event => { event.preventDefault(); void saveTask() }}>
          <label>Task title<input value={title} onChange={event => setTitle(event.target.value)} maxLength={200} required disabled={busy} /></label>
          <label>Due date<input type="date" value={dueDate} onChange={event => setDueDate(event.target.value)} disabled={busy} /></label>
          <label>Priority<select value={priority} onChange={event => setPriority(event.target.value as TaskPriority)} disabled={busy}>
            {priorities.map(value => <option key={value} value={value}>{value}</option>)}
          </select></label>
          {editingId === null && <label>Assign to employee<select value={assigneeId} onChange={event => setAssigneeId(event.target.value)} disabled={busy || employeeLoading}>{employeeOptions(null)}</select></label>}
          <button type="submit" disabled={busy}>{saving ? 'Saving…' : editingId === null ? 'Create task' : 'Save task changes'}</button>
          {editingId !== null && <button type="button" onClick={resetForm} disabled={busy}>Cancel task edit</button>}
        </form></details>
        <RefreshButton label="Refresh employees" onClick={() => void loadEmployees()} disabled={busy || employeeLoading} busy={employeeLoading}/>
        {employeeError && <p role="alert">{employeeError}</p>}
      </>}
      {mutationError && <p role="alert">{mutationError}</p>}
      {message && <p role="status">{message}</p>}
      <form className="product-form" onSubmit={event => {
        event.preventDefault(); void results.load(0, { status: statusFilter, priority: priorityFilter, assigneeId: canManage ? assigneeFilter : '' })
      }}>
        <label>Filter by status<select value={statusFilter} onChange={event => setStatusFilter(event.target.value)} disabled={busy}>
          <option value="">All tasks</option><option value="TODO">To do</option><option value="IN_PROGRESS">In progress</option><option value="DONE">Done</option>
        </select></label>
        <label>Filter by priority<select value={priorityFilter} onChange={event => setPriorityFilter(event.target.value)} disabled={busy}>
          <option value="">All priorities</option>{priorities.map(value => <option key={value} value={value}>{value}</option>)}
        </select></label>
        {canManage && <label>Filter by assignee<select value={assigneeFilter} onChange={event => setAssigneeFilter(event.target.value)} disabled={busy || employeeLoading}>
          <option value="">All employees</option>{employees.map(employee => <option key={employee.id} value={employee.id}>{employee.displayName || employee.email}</option>)}
        </select></label>}
        <button type="submit" disabled={busy}>{results.loading ? 'Loading…' : 'Load tasks'}</button>
        <button type="button" disabled={busy} onClick={() => { setStatusFilter(''); setPriorityFilter(''); setAssigneeFilter(''); void results.load(0, {}) }}>Clear task filters</button>
      </form>

      {results.appliedFilters.before && <p>Showing unfinished tasks due before {results.appliedFilters.before}. Use Clear task filters to see everything.</p>}
      {results.error && <p role="alert">{results.error}</p>}
      {results.data && !results.loading && !results.error && results.data.totalItems === 0 && <p>No tasks match these filters.</p>}
      <div className="table-scroll"><table aria-busy={results.loading}>
        <thead><tr><th>Task</th><th>Status</th><th>Priority</th><th>Due date</th>{canManage && <th>Assignee</th>}<th>Actions</th></tr></thead>
        <tbody>{results.data?.items.map(task => <tr key={task.id}>
          <td>{task.title}</td><td><span className={`badge status-${task.status.toLowerCase()}`}>{task.status === 'IN_PROGRESS' ? 'In progress' : task.status === 'TODO' ? 'To do' : 'Done'}</span></td><td><span className={`badge priority-${task.priority.toLowerCase()}`}>{task.priority[0] + task.priority.slice(1).toLowerCase()}</span></td><td>{task.dueDate ?? '—'}</td>
          {canManage && <td><select aria-label={`Assignee for ${task.title}`} value={task.assigneeId === null ? '' : String(task.assigneeId)} disabled={busy || employeeLoading}
            onChange={event => void changeTask(task, 'assignment', event.target.value)}>{employeeOptions(task.assigneeId)}</select></td>}
          <td className="row-actions">
            <button type="button" disabled={busy || task.status === 'IN_PROGRESS'} onClick={() => void changeTask(task, 'status', 'IN_PROGRESS')}>Start</button>
            <button type="button" disabled={busy || task.status === 'DONE'} onClick={() => void changeTask(task, 'status', 'DONE')}>Complete</button>
            <button type="button" disabled={busy || task.status === 'TODO'} onClick={() => void changeTask(task, 'status', 'TODO')}>Reopen</button>
            {canManage && <>
              <button type="button" disabled={busy} onClick={() => editTask(task)}>Edit task</button>
              <button className="danger" type="button" disabled={busy} onClick={() => void deleteTask(task)}>Delete task</button>
            </>}
          </td>
        </tr>)}</tbody>
      </table></div>
      {!results.data && !results.loading && <p className="empty-state">Select Load tasks to see what needs doing.</p>}
      <Pagination pageSize={results.pageSize} onSizeChange={results.setPageSize} data={results.data} disabled={busy} onPage={page => void results.load(page)} />
      <footer className="section-downloads"><span>Export tasks</span><DownloadLink href={`/api/tasks/export${exportQuery ? `?${exportQuery}` : ''}`} label="Download task report (CSV)"/></footer>
    </section>
  )
}
