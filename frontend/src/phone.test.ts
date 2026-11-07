import { expect, it } from 'vitest'
import { formatPhone, phonePattern } from './phone'
it('formats typed and pasted numbers without adding trailing punctuation', () => {
  expect(formatPhone('')).toBe('')
  expect(formatPhone('555')).toBe('(555')
  expect(formatPhone('555123')).toBe('(555)-123')
  expect(formatPhone('5551234567')).toBe('(555)-123-4567')
  expect(formatPhone('(555)-123-4567')).toBe('(555)-123-4567')
  const complete = new RegExp(`^(?:${phonePattern})$`)
  expect(complete.test(formatPhone('5551234'))).toBe(false)
  expect(complete.test(formatPhone('5551234567'))).toBe(true)
})
