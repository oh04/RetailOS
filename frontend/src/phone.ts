export const phonePattern = '\\([0-9]{3}\\)-[0-9]{3}-[0-9]{4}'
export function formatPhone(value: string): string {
  const digits = value.replace(/[^0-9]/g, '').slice(0, 10)
  if (!digits) return ''
  if (digits.length <= 3) return `(${digits}`
  if (digits.length <= 6) return `(${digits.slice(0, 3)})-${digits.slice(3)}`
  return `(${digits.slice(0, 3)})-${digits.slice(3, 6)}-${digits.slice(6)}`
}
