export function quantity(value) {
  if (value == null) return '—'
  return String(value).replace(/(\.\d*?[1-9])0+$|\.0+$/, '$1')
}

// Quantities come from MySQL DECIMAL. Add their integer coefficients without rounding.
export function sum(values) {
  if (!values.length) return '0'
  const parts = values.map(value => String(value).split('.'))
  const scale = Math.max(...parts.map(part => part[1]?.length || 0))
  const total = parts.reduce((n,[whole,fraction='']) => n + BigInt(whole + fraction.padEnd(scale, '0')), 0n)
  const digits = String(total).padStart(scale + 1, '0')
  return scale ? quantity(digits.slice(0, -scale) + '.' + digits.slice(-scale)) : digits
}
