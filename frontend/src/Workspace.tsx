import './App.css'
import WorkspaceNavigation from './WorkspaceNavigation'
import type { NavigationGroup } from './WorkspaceNavigation'
import DownloadLink from './DownloadLink'
import RulesPanel from './RulesPanel'
import { useCallback, useState } from 'react'
import type { Product, UserResponse } from './types'
import TaskPanel from './TaskPanel'
import HomePanel from './HomePanel'
import ProductDetails from './ProductDetails'
import InlineProductField from './InlineProductField'
import StorePolicyPanel from './StorePolicyPanel'
import SlowSellingPanel from './SlowSellingPanel'
import SlowSalesNotice from './SlowSalesNotice'
import ExpirationReport from './ExpirationReport'
import OverdueReport from './OverdueReport'
import AlertsPanel from './AlertsPanel'
import AuditPanel from './AuditPanel'
import UsersPanel from './UsersPanel'
import ScheduleAlerts from './ScheduleAlerts'
import WorkforcePanel from './WorkforcePanel'
import SettingsPanel from './SettingsPanel'
import BackroomPanel from './BackroomPanel'
import SectionSelect from './SectionSelect'
import InventoryExportPanel from './InventoryExportPanel'
import Pagination from './Pagination'
import { apiJson, errorMessage } from './api'
import { queryString, usePagedResource } from './usePagedResource'

type Props = { user: UserResponse }
export default function Workspace({ user }: Props) {
  const canManage = user.role !== 'EMPLOYEE'
  const [view, setView] = useState('overview')
  const inventory = usePagedResource<Product>('/api/products/page')
  const [floorCapacity, setFloorCapacity] = useState('0')
  const [backroomQuantity, setBackroomQuantity] = useState('0')
  const [alertPercent, setAlertPercent] = useState('20')
  const [price, setPrice] = useState('0.00')
  const [taskPreset, setTaskPreset] = useState<{ status: string; revision: number } | null>(null)
  const [name, setName] = useState('')
  const [quantity, setQuantity] = useState('0')
  const [category, setCategory] = useState('')
  const [expirationDate, setExpirationDate] = useState('')
  const [searchOpen, setSearchOpen] = useState(false)
  const [searchQuery, setSearchQuery] = useState('')
  const [categoryFilter, setCategoryFilter] = useState('')
  const [stockAmount, setStockAmount] = useState('1')
  const [saving, setSaving] = useState(false)
  const [message, setMessage] = useState('')
  const [mutationError, setMutationError] = useState('')
  const [selectedProduct, setSelectedProduct] = useState<Product | null>(null)
  const [revision, setRevision] = useState(0)
  const changed = useCallback(() => setRevision(value => value + 1), [])
  const busy = saving || inventory.loading
  const amount = Number(stockAmount)
  const validAmount = Number.isInteger(amount) && amount >= 1 && amount <= 2147483647

  function resetProductForm() {
    setName(''); setQuantity('0'); setCategory(''); setExpirationDate(''); setFloorCapacity('0'); setBackroomQuantity('0'); setAlertPercent('20'); setPrice('0.00')
  }
  async function saveProduct() {
    if (!canManage) return
    setSaving(true); setMutationError(''); setMessage('')
    try {
      const saved = await apiJson<Product>('/api/products', {
        method: 'POST', headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ name: name.trim(), quantity: Number(quantity), category: category.trim() || null, expirationDate: expirationDate || null, floorCapacity: Number(floorCapacity), backroomQuantity: Number(backroomQuantity), alertPercent: Number(alertPercent), price: Number(price) }),
      })
      setSelectedProduct(current => current?.id === saved.id ? saved : current)
      setMessage('Product created successfully.')
      resetProductForm(); changed()
      await inventory.refresh()
    } catch (error) { setMutationError(errorMessage(error)) }
    finally { setSaving(false) }
  }
  async function adjustStock(id: number, change: number) {
    if (!canManage || !Number.isInteger(change) || change === 0 || Math.abs(change) > 2147483647) return
    setSaving(true); setMutationError(''); setMessage('')
    try {
      const saved = await apiJson<Product>(`/api/products/${id}/adjustments`, {
        method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ change }),
      })
      setSelectedProduct(current => current?.id === saved.id ? saved : current)
      setMessage('Stock updated successfully.'); changed()
      await inventory.refresh()
    } catch (error) { setMutationError(errorMessage(error)) }
    finally { setSaving(false) }
  }
  async function deleteProduct(product: Product) {
    if (!canManage || !window.confirm(`Delete "${product.name}"? This cannot be undone.`)) return
    setSaving(true); setMutationError(''); setMessage('')
    try {
      await apiJson<void>(`/api/products/${product.id}`, { method: 'DELETE' })
      setSelectedProduct(current => current?.id === product.id ? null : current)
      setMessage('Product deleted successfully.'); changed()
      await inventory.refresh()
    } catch (error) { setMutationError(errorMessage(error)) }
    finally { setSaving(false) }
  }
  function productSaved(product: Product) { setSelectedProduct(current => current?.id === product.id ? product : current); changed(); void inventory.refresh() }
  function sectionDeleted(deleted: string) {
    setCategoryFilter(current => current.toLowerCase() === deleted.toLowerCase() ? '' : current)
    setSelectedProduct(current => current?.category.toLowerCase() === deleted.toLowerCase() ? { ...current, category: 'Uncategorized' } : current)
    changed(); void inventory.load(0, { q: searchQuery.trim() })
  }
  const groups: NavigationGroup[] = [
    { id: 'home', label: 'Home', items: [{ id: 'overview', label: 'Today' }] },
    { id: 'inventory', label: 'Inventory', items: [{ id: 'inventory', label: 'Products' }, { id: 'priorities', label: 'Priority pulls' }] },
    { id: 'tasks', label: 'Tasks', items: [{ id: 'tasks', label: 'Task list' }, { id: 'overdue', label: 'Overdue' }] },
    { id: 'team', label: 'Team', items: [{ id: 'scheduler', label: canManage ? 'Scheduler' : 'My schedule' }, ...(canManage ? [{ id: 'daily', label: 'Daily grid' }, { id: 'people', label: 'People' }, { id: 'attendance', label: 'Attendance' }] : []), { id: 'hours', label: canManage ? 'Hours' : 'My hours' }, ...(user.role !== 'BOSS' ? [{ id: 'clock', label: 'Time clock' }] : []), { id: 'availability', label: 'Availability' }, { id: 'time-off', label: 'Time off' }, { id: 'callouts', label: 'Callouts' }] },
    { id: 'reports', label: 'Reports', items: [{ id: 'reports', label: 'Alerts' }, { id: 'expiration', label: 'Expiration' }, ...(canManage ? [{ id: 'slow-selling', label: 'Slow selling' }] : []), { id: 'export', label: 'Inventory export' }, ...(canManage ? [{ id: 'audit', label: 'Activity' }] : [])] },
    { id: 'settings', label: 'Settings', items: [{ id: 'settings', label: 'My account' }, ...(user.role === 'BOSS' ? [{ id: 'store-hours', label: 'Store hours' }, { id: 'departments', label: 'Departments' }, { id: 'pay-period', label: 'Pay periods' }, { id: 'store-defaults', label: 'Store defaults' }] : []), ...(canManage ? [{ id: 'rules', label: 'Rules & reference' }] : [])] },
  ]
  const exportQuery = queryString({ category: inventory.appliedFilters.category ?? '' })

  return (
    <main className="app">
      <header className="store-header"><h1>RetailOS</h1><div className="header-search"><button aria-expanded={searchOpen} onClick={() => setSearchOpen(v => !v)}><svg width="18" height="18" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2" aria-hidden="true"><circle cx="10.5" cy="10.5" r="6.5" /><path d="m16 16 5 5" /></svg>Search products</button>{searchOpen && <form onSubmit={e => { e.preventDefault(); setSelectedProduct(null); setCategoryFilter(''); setView('inventory'); setSearchOpen(false); void inventory.load(0, { q: searchQuery.trim() }) }}><input autoFocus aria-label="Search products" type="search" placeholder="Product name…" value={searchQuery} onChange={e => setSearchQuery(e.target.value)} /><button>Search</button></form>}</div></header>
      {canManage && <SlowSalesNotice revision={revision} onOpen={() => setView('slow-selling')} />}
      <ScheduleAlerts onOpen={() => setView('callouts')} />
      <WorkspaceNavigation groups={groups} value={view} onChange={setView} />
      {view === 'overview' && <HomePanel revision={revision} onNavigate={target => {
        if (['daily', 'hours'].includes(target)) { setView(target === 'daily' && !canManage ? 'scheduler' : target); return }
        if (target === 'priorities') { setView('priorities'); return }
        if (['tasks', 'TODO', 'IN_PROGRESS', 'DONE', 'overdue'].includes(target)) {
          setView('tasks'); setTaskPreset(current => ({ status: target, revision: (current?.revision ?? 0) + 1 })); return
        }
        setView('inventory'); void inventory.load(0, target === 'lowStock' ? { lowStock: 'true' } : {})
        requestAnimationFrame(() => document.getElementById('inventory-heading')?.scrollIntoView?.({ block: 'start' }))
      }} />}
      <div hidden={view !== 'inventory'}>
        <div hidden={selectedProduct !== null}>
          <section aria-labelledby="inventory-heading">
            <h2 id="inventory-heading">Inventory</h2>
            {canManage && <details className="entry-form"><summary>Add a product</summary><form className="product-form" onSubmit={event => { event.preventDefault(); void saveProduct() }}>
              <label>Product name<input value={name} onChange={event => setName(event.target.value)} required maxLength={200} disabled={busy} /></label>
              <label>On floor<input type="number" value={quantity} onChange={event => setQuantity(event.target.value)} required min="0" max="2147483647" step="1" disabled={busy} /></label>
              <SectionSelect value={category} onChange={setCategory} canCreate disabled={busy} refreshVersion={revision} onDeleted={sectionDeleted} />
              <label>Floor capacity<input type="number" min="0" max="2147483647" required value={floorCapacity} onChange={event => setFloorCapacity(event.target.value)} disabled={busy} /></label>
              <label>In backroom<input type="number" min="0" max="2147483647" required value={backroomQuantity} onChange={event => setBackroomQuantity(event.target.value)} disabled={busy} /></label>
              <label>Alert at (% of capacity)<input type="number" min="1" max="100" required value={alertPercent} onChange={event => setAlertPercent(event.target.value)} disabled={busy} /></label>
              <label>Price<input type="number" min="0" max="9999999999.99" step="0.01" required value={price} onChange={event => setPrice(event.target.value)} disabled={busy} /></label>
              <p className="field-help">Alert at {Math.ceil(Number(floorCapacity) * Number(alertPercent) / 100) || 0} floor units. </p>
              <label>Initial batch expires<input type="date" value={expirationDate} onChange={event => setExpirationDate(event.target.value)} disabled={busy} /></label>
              <button type="submit" disabled={busy}>{saving ? 'Saving…' : 'Create product'}</button>
            </form></details>}
            {mutationError && <p role="alert">{mutationError}</p>}
            {message && <p role="status">{message}</p>}
            <div className="inventory-toolbar">
              <form className="product-form" onSubmit={event => {
                event.preventDefault(); void inventory.load(0, { q: searchQuery.trim(), category: categoryFilter.trim() })
              }}>
                <label>Product name<input type="search" aria-label="Filter product name" value={searchQuery} onChange={event => setSearchQuery(event.target.value)} disabled={busy} /></label>
                <SectionSelect value={categoryFilter} onChange={setCategoryFilter} filter disabled={busy} refreshVersion={revision} canDelete={canManage} onDeleted={sectionDeleted} />
                <button type="submit" disabled={busy}>{inventory.loading ? 'Loading…' : 'Load inventory'}</button>
                <button type="button" disabled={busy} onClick={() => { setSearchQuery(''); setCategoryFilter(''); void inventory.load(0, {}) }}>Clear filters</button>
              </form>
              {canManage && <label>Units to receive or sell<input type="number" value={stockAmount} onChange={event => setStockAmount(event.target.value)} min="1" max="2147483647" step="1" disabled={busy} /></label>}
            </div>
            {inventory.appliedFilters.lowStock && <p className="field-help">Showing products at or below their floor alert level. Use Clear filters to see everything.</p>}
            {inventory.error && <p role="alert">{inventory.error}</p>}
            {inventory.data && !inventory.loading && !inventory.error && inventory.data.totalItems === 0 && <p>No products match these filters.</p>}
            <div className="table-scroll"><table aria-busy={inventory.loading}>
              <thead><tr><th>ID</th><th>Product</th><th>On floor / capacity</th><th>Backroom</th><th>Price</th><th>Section</th><th>Expires</th><th>Actions</th></tr></thead>
              <tbody>{inventory.data?.items.map(product => <tr key={product.id} onClick={() => setSelectedProduct(product)}>
                <td>{product.id}</td><td><button className="product-name" onClick={e => { e.stopPropagation(); setSelectedProduct(product) }}>{product.name}</button></td>
                <td><InlineProductField product={product} field="quantity" label="on floor" canManage={canManage} onSaved={productSaved} /> / <InlineProductField product={product} field="floorCapacity" label="floor capacity" canManage={canManage} onSaved={productSaved} /></td>
                <td><InlineProductField product={product} field="backroomQuantity" label="backroom quantity" canManage={canManage} onSaved={productSaved} /></td>
                <td><InlineProductField product={product} field="price" label="price" canManage={canManage} onSaved={productSaved} /></td><td>{product.category}</td><td>{product.expirationDate ?? '—'}</td>
                <td className="row-actions" onClick={e => e.stopPropagation()}>{canManage && <><button type="button" onClick={() => void adjustStock(product.id, amount)} disabled={busy || !validAmount}>Receive</button><button type="button" onClick={() => void adjustStock(product.id, -amount)} disabled={busy || !validAmount || product.quantity < amount}>Sell</button></>}</td>
              </tr>)}</tbody>
            </table></div>
            {!inventory.data && !inventory.loading && <p className="empty-state">Ready when you are. Select Load inventory to see your products.</p>}
            <Pagination pageSize={inventory.pageSize} onSizeChange={inventory.setPageSize} data={inventory.data} disabled={busy} onPage={page => void inventory.load(page)} />
            <footer className="section-downloads"><span>Export inventory</span><DownloadLink href="/api/products/export" label="Download all inventory CSV" text="All products" />{inventory.appliedFilters.category && <DownloadLink href={`/api/products/export?${exportQuery}`} label="Download this section CSV" text="This section" />}</footer>
          </section>
        </div>
        {selectedProduct && <ProductDetails key={selectedProduct.id} product={selectedProduct} canManage={canManage} revision={revision} onBack={() => setSelectedProduct(null)} onSaved={productSaved} onDelete={() => void deleteProduct(selectedProduct)} />}
      </div>
      {view === 'priorities' && <BackroomPanel refreshVersion={revision} onChanged={() => { changed(); void inventory.refresh() }} />}
      {view === 'tasks' && <TaskPanel canManage={canManage} onChanged={changed} preset={taskPreset} />}
      {view === 'overdue' && <OverdueReport />}
      {['scheduler', 'daily', 'hours', 'clock', 'availability', 'time-off', 'callouts', 'attendance', 'store-hours', 'departments', 'pay-period'].includes(view) && <WorkforcePanel key={view} user={user} page={view} />}
      <div hidden={view !== 'settings'}><SettingsPanel canManage={canManage} onDemo={() => { changed(); void inventory.refresh() }} /></div>
      {view === 'reports' && <AlertsPanel />}
      {view === 'expiration' && <ExpirationReport canManage={canManage} onChanged={() => { changed(); void inventory.refresh() }} />}
      {view === 'export' && <InventoryExportPanel />}
      {view === 'people' && canManage && <UsersPanel isBoss={user.role === 'BOSS'} onChanged={changed} />}
      {view === 'audit' && canManage && <AuditPanel />}
      {view === 'store-defaults' && user.role === 'BOSS' && <StorePolicyPanel />}
      {view === 'slow-selling' && canManage && <SlowSellingPanel onOpen={id => { void apiJson<Product>(`/api/products/${id}`).then(p => { setSelectedProduct(p); setView('inventory') }).catch(e => setMutationError(errorMessage(e))) }} />}
      {view === 'rules' && canManage && <RulesPanel />}
    </main>
  )
}