export const operations = {
  receipt: { title: '原料入库', name: '入库单', help: '根据进货凭证，登记实收原料的批号与数量。' },
  production: { title: '生产投料', name: '生产单', help: '登记本次生产的实际投料批次、耗用量和产出。' },
  shipment: { title: '仓库出库', name: '出库单', help: '选择收货门店，按实际发出的成品批次逐行登记。' }
}
export const labels = {
  ...Object.fromEntries(Object.entries(operations).map(([key, value]) => [key, value.title])),
  investigation: '双批次调查', recalls: '召回处置', complaints: '门店投诉', tasks: '门店核查'
}
export const workspaces = {
  QUALITY: ['investigation', 'recalls'],
  WAREHOUSE: ['receipt', 'production', 'shipment', 'recalls'],
  STORE: ['complaints', 'tasks']
}
export const categoryLabels = { RAW: '原料', SEMI: '半成品', FINISHED: '成品' }
export const recallHref = number => '#/recalls/' + encodeURIComponent(number)
export const taskHref = id => '#/tasks/' + encodeURIComponent(id)
export function investigationHref({ id, pair, roots = [], target }) {
  const query = new URLSearchParams()
  if (!id && pair) { query.set('a', pair[0]); query.set('b', pair[1]) }
  if (roots.length) query.set('roots', roots.join(','))
  if (roots.length && target) query.set('target', target)
  return '#/investigation' + (id ? '/' + encodeURIComponent(id) : '') + (query.size ? '?' + query : '')
}
export function documentHref(type, number, line, from) {
  const params = new URLSearchParams()
  if (line) params.set('line', line)
  if (from) params.set('from', from)
  return '#/documents/' + type + '/' + encodeURIComponent(number) + (params.size ? '?' + params : '')
}
export function readRoute() {
  const [path, search] = location.hash.replace(/^#\/?/, '').split('?')
  const parts = path.split('/')
  const query = new URLSearchParams(search)
  if (!path) return { type: 'home' }
  if (parts[0] === 'investigation' && (parts.length === 1 || (parts.length === 2 && /^\d+$/.test(parts[1])))) {
    const ids = key => (query.get(key) || '').split(',').filter(x => /^[1-9]\d*$/.test(x)).map(Number)
    return {type:'investigation', number:parts[1], href:location.hash, pair:[query.get('a'),query.get('b')],
      roots:ids('roots'), target:Number(query.get('target')) || null}
  }
  if (parts.length === 1 && Object.hasOwn(labels, parts[0])) return { type: parts[0] }
  try {
    if (parts.length === 2 && ['recalls', 'tasks'].includes(parts[0]) && parts[1]) {
      return { type: parts[0], number: decodeURIComponent(parts[1]) }
    }
    if (parts.length === 3 && parts[0] === 'documents' && Object.hasOwn(operations, parts[1]) && parts[2]) {
      const line = Number(query.get('line'))
      const from = query.get('from') || ''
      return { type: parts[1], documentNo: decodeURIComponent(parts[2]), line: line > 0 ? line : null,
        from: /^#\/investigation(?:\/\d+)?(?:\?[^#\s]*)?$/.test(from) ? from : null }
    }
  } catch { return null }
  return null
}
