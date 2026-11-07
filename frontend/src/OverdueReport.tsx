import DownloadLink from './DownloadLink'
import { useState } from 'react'
import type { Task } from './types'
import { apiFetch, requireOk, errorMessage } from './api'

function OverdueReport() {
    const [before, setBefore] = useState('')
    const [reportedBefore, setReportedBefore] = useState('')
    const [tasks, setTasks] = useState<Task[]>([])
    const [loading, setLoading] = useState(false)
    const [error, setError] = useState('')
    const [hasLoaded, setHasLoaded] = useState(false)

    async function loadReport() {
        setLoading(true)
        setError('')
        setTasks([])
        setHasLoaded(false)
        try {
            const response = await apiFetch(`/api/tasks/overdue?before=${before}`)
            await requireOk(response)
            const data: Task[] = await response.json()
            setTasks(data)
            setReportedBefore(before)
            setHasLoaded(true)
        } catch (error) {
            setError(errorMessage(error))
        } finally {
            setLoading(false)
        }
    }

    return (
        <section>
            <h2>Overdue tasks</h2>
            <form className="product-form" onSubmit={(event) => {
                event.preventDefault()
                void loadReport()
            }}>
                <label>
                    Deadline before
                    <input type="date" value={before} onChange={(event) => setBefore(event.target.value)} required />
                </label>
                <button type="submit" disabled={loading}>
                    {loading ? 'Loading…' : 'Run report'}
                </button>
            </form>
            {error && <p role="alert">{error}</p>}

            {hasLoaded && <p>Unfinished tasks due before {reportedBefore}</p>}
            {hasLoaded && tasks.length === 0 && <p>No unfinished tasks are overdue before this date.</p>}
            <div className="table-scroll"><table>
                <thead>
                    <tr>
                        <th>Task</th>
                        <th>Status</th><th>Priority</th><th>Assignee ID</th>
                        <th>Due date</th>
                    </tr>
                </thead>
                <tbody>
                    {tasks.map((task) => (
                        <tr key={task.id}>
                            <td>{task.title}</td>
                            <td>{task.status}</td><td>{task.priority}</td><td>{task.assigneeId ?? 'Unassigned'}</td>
                            <td>{task.dueDate}</td>
                        </tr>
                    ))}
                </tbody>
            </table></div>
            {hasLoaded&&<footer className="section-downloads"><span>Export overdue tasks</span><DownloadLink href={`/api/tasks/export?before=${reportedBefore}`} label="Download this report CSV"/></footer>}
        </section>
    )
}

export default OverdueReport