export const operations = {
  receipt: { title: '原料入库', name: '入库单', help: '根据进货凭证，登记实收原料的批号与数量。' },
  production: { title: '生产投料', name: '生产单', help: '登记本次生产的实际投料批次、耗用量和产出。' },
  shipment: { title: '仓库出库', name: '出库单', help: '选择收货门店，按实际发出的成品批次逐行登记。' }
}

export const categoryLabels = { RAW: '原料', SEMI: '半成品', FINISHED: '成品' }

export function documentHref(type, number) {
  return '#/documents/' + type + '/' + encodeURIComponent(number)
}

export function readRoute() {
  const parts = location.hash.replace(/^#\/?/, '').split('/')
  if (parts.length === 1 && !parts[0]) return { type: 'receipt' }
  if (parts.length === 1 && Object.hasOwn(operations, parts[0])) return { type: parts[0] }
  if (parts.length === 3 && parts[0] === 'documents' && Object.hasOwn(operations, parts[1]) && parts[2]) {
    try {
      return { type: parts[1], documentNo: decodeURIComponent(parts[2]) }
    } catch {
      return null
    }
  }
  return null
}
