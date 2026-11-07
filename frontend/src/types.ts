export type Product = {
  id: number
  name: string
  quantity: number
  category: string
  expirationDate: string | null
  floorCapacity?: number
  backroomQuantity?: number
  alertPercent?: number
  price?: number
}
export type TaskStatus = 'TODO' | 'IN_PROGRESS' | 'DONE'
export type TaskPriority = 'LOW' | 'MEDIUM' | 'HIGH'
export type Task = {
  id: number
  title: string
  status: TaskStatus
  createdAt: string
  dueDate: string | null
  priority: TaskPriority
  assigneeId: number | null
}
export type InventorySummary = { productCount: number; totalUnits: number; lowStockCount: number }
export type TaskSummary = {
  totalTasks: number
  todoTasks: number
  inProgressTasks: number
  completedTasks: number
  overdueTasks: number
}
export type DashboardSummary = { asOf: string; inventory: InventorySummary; tasks: TaskSummary }
export type InventoryAlerts = {
  asOf: string
  through: string
  lowStockProducts: Product[]
  expiringProducts: Product[]
  overdueTasks: Task[]
}
export type StockAdjustment = {
  id: number
  productId: number
  change: number
  resultingQuantity: number
  createdAt: string
  actorId: number | null
  actorEmail: string | null
}
export type UserResponse = { setupRequired?: boolean; employeeId?: string; id: number; email: string; role: 'EMPLOYEE' | 'MANAGER' | 'BOSS' }
export type PageResponse<T> = { items: T[]; page: number; size: number; totalItems: number; totalPages: number }
export type AuditEvent = {
  id: number
  actorId: number | null
  actorEmail: string
  action: string
  entityType: string
  entityId: number
  details: string
  createdAt: string
}
