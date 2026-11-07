import { expect, it } from 'vitest'
import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import InventoryExportPanel from './InventoryExportPanel'

it('combines and encodes CSV filters', async () => {
  render(<InventoryExportPanel />)
  const user = userEvent.setup()
  await user.type(screen.getByLabelText('Export section'), 'Food & Drink')
  await user.type(screen.getByLabelText('Export maximum quantity'), '10')
  const link = screen.getByRole('link', { name: 'Download filtered inventory CSV' })
  const url = new URL(link.getAttribute('href')!, 'http://localhost')
  expect(url.searchParams.get('category')).toBe('Food & Drink')
  expect(url.searchParams.get('threshold')).toBe('10')
  expect(url.searchParams.has('through')).toBe(false)
})
