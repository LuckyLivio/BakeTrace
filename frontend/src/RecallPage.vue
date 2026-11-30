<script setup>
import { computed, onActivated, ref, watch } from 'vue'
import { requestJson } from './api.js'
import { categoryLabels, recallHref } from './navigation.js'
import { quantity, sum } from './quantity.js'

const props = defineProps({ number: String, role: String })
const entries = ref([])
const detail = ref(null)
const error = ref('')
const busy = ref(false)
let sequence = 0

async function load() {
  const attempt = ++sequence
  busy.value = true
  error.value = ''
  detail.value = null
  try {
    const data = await requestJson('/api/recalls' + (props.number ? '/' + encodeURIComponent(props.number) : ''))
    if (attempt !== sequence) return
    if (props.number) detail.value = data
    else entries.value = data
  } catch (e) {
    if (attempt === sequence) error.value = e.message
  } finally {
    if (attempt === sequence) busy.value = false
  }
}
onActivated(load)
watch(() => props.number, load)

const finished = computed(() => (detail.value?.lots || []).filter(lot => lot.category === 'FINISHED')
  .sort((a, b) => a.lotId - b.lotId))
const materials = computed(() => (detail.value?.lots || []).filter(lot => lot.category !== 'FINISHED'))
const frozenTotal = computed(() => sum(finished.value.map(lot => lot.frozenQuantity)))
const stores = computed(() => (detail.value?.tasks || []).map(task => {
  const complete = task.status === 'COMPLETED'
  const received = complete && task.lines.every(line => line.received != null)
    ? sum(task.lines.map(line => line.received)) : null
  const differences = complete ? task.lines.filter(line => {
    if ([line.expected, line.received, line.remaining, line.sold].some(n => n == null)) return false
    return quantity(line.received) !== quantity(line.expected)
      || sum([line.remaining, line.sold]) !== quantity(line.received)
  }) : []
  return { ...task, complete, received, differences, byLot: new Map(task.lines.map(line => [line.lotId, line])) }
}))

function differenceText(line) {
  const delta = BigInt(quantity(line.received)) - BigInt(quantity(line.expected))
  if (delta < 0n) return '少收 ' + (-delta) + ' 件'
  if (delta > 0n) return '多收 ' + delta + ' 件'
  return '尚存与已售合计和实收不符'
}
</script>

<template>
  <section v-if="error" class="panel notice error" role="alert">
    {{ error }} <button class="text-button" @click="load">重试</button>
  </section>
  <p v-else-if="busy" class="loading" role="status">正在读取召回记录…</p>
  <section v-else-if="!number" class="panel">
    <div class="panel-heading"><h2>已确认召回</h2><button class="secondary compact" @click="load">刷新</button></div>
    <p v-if="!entries.length" class="empty-note">暂无已确认的召回。</p>
    <div v-else class="table-viewport">
      <table class="line-table"><thead><tr><th>召回单号</th><th>调查</th><th>核实理由</th><th>确认人</th></tr></thead>
        <tbody><tr v-for="r in entries" :key="r.recallNo">
          <td><a :href="recallHref(r.recallNo)">{{ r.recallNo }}</a></td><td>{{ r.investigationId }}</td>
          <td class="wrap">{{ r.reason }}</td><td>{{ r.confirmedBy }}</td>
        </tr></tbody>
      </table>
    </div>
  </section>

  <article v-else-if="detail" class="recall-record">
    <header class="record-head">
      <div class="record-identifiers">
        <h2 data-testid="recall-no">{{ detail.recallNo }}</h2>
        <div class="record-roots">
          <span class="quiet">核实源头</span>
          <span v-for="root in detail.roots" :key="root.lotId" class="source-lot">{{ root.itemName }} <b>{{ root.lotNo }}</b></span>
        </div>
      </div>
      <div class="record-meta">
        <span>确认人 {{ detail.confirmedBy }}</span>
        <time :datetime="detail.createdAt">{{ detail.createdAt?.replace('T', ' ') }}</time>
        <a v-if="role === 'QUALITY'" :href="'#/investigation/' + detail.investigationId">调查 {{ detail.investigationId }}</a>
        <span v-else>调查 {{ detail.investigationId }}</span>
      </div>
      <p class="reason"><span>核实理由</span> {{ detail.reason }}</p>
    </header>

    <div class="record-body">
      <div class="ledger-area">
        <section aria-labelledby="ledger-title">
          <div class="area-title"><h3 id="ledger-title">成品批次对账</h3><span>确认时快照（件）</span></div>
          <div v-if="finished.length" class="ledger-scroll" tabindex="0" role="region" aria-label="成品批次对账表，可横向滚动">
            <table class="ledger" data-testid="recall-ledger" :style="{ minWidth: (11 + stores.length * 5.5) + 'rem' }">
              <thead><tr>
                <th scope="col">成品批次</th><th scope="col" class="amount frozen">仓库冻结</th>
                <th v-for="store in stores" :key="store.storeId" scope="col" class="amount" :data-store-id="store.storeId">
                  <span>{{ store.storeName }}</span><small>应核查</small>
                </th>
              </tr></thead>
              <tbody><tr v-for="lot in finished" :key="lot.lotId" data-testid="ledger-row" :data-lot-id="lot.lotId">
                <th scope="row"><span class="batch">{{ lot.lotNo }}</span><span class="product-name">{{ lot.itemName }}</span></th>
                <td class="amount frozen">{{ quantity(lot.frozenQuantity) }}</td>
                <td v-for="store in stores" :key="store.storeId" class="amount" :data-store-id="store.storeId">
                  {{ quantity(store.byLot.get(lot.lotId)?.expected ?? '0') }}
                </td>
              </tr></tbody>
              <tfoot><tr data-testid="ledger-total">
                <th scope="row">合计</th><td class="amount total-frozen">{{ frozenTotal }}</td>
                <td v-for="store in stores" :key="store.storeId" class="amount" :data-store-id="store.storeId">
                  {{ quantity(store.totalExpected) }}
                </td>
              </tr></tfoot>
            </table>
          </div>
          <p v-else class="empty-note">本次召回未涉及成品批次。</p>
        </section>

        <section v-if="materials.length" class="material-area" aria-labelledby="material-title" data-testid="recall-materials">
          <h3 id="material-title">原料与半成品冻结</h3>
          <dl class="material-list"><div v-for="lot in materials" :key="lot.lotId">
            <dt><b>{{ lot.lotNo }}</b><span>{{ lot.itemName }}<small>{{ categoryLabels[lot.category] }}</small></span></dt>
            <dd>{{ quantity(lot.frozenQuantity) }} <span>{{ lot.unit }}</span></dd>
          </div></dl>
        </section>
      </div>

      <section class="receipt-area" aria-labelledby="receipt-title" data-testid="recall-receipts">
        <div class="area-title"><h3 id="receipt-title">门店核查回执</h3></div>
        <p v-if="!stores.length" class="empty-note">受影响成品尚无出库记录。</p>
        <div v-for="store in stores" :key="store.id" class="shop" data-testid="receipt-task" :data-task-id="store.id">
          <div class="shop-head"><h4>{{ store.storeName }}</h4>
            <span :class="['status', { complete: store.complete }]">{{ store.complete ? '已回执' : '待核查' }}</span>
          </div>
          <div class="receipt-counts">
            <span>应核查 <b>{{ quantity(store.totalExpected) }}</b> 件</span>
            <span v-if="store.complete" :class="{ differs: store.received !== quantity(store.totalExpected) }">实收 <b>{{ quantity(store.received) }}</b> 件</span>
          </div>
          <div v-for="line in store.differences" :key="line.lotId" class="difference">
            <strong>{{ line.lotNo }} <span>{{ differenceText(line) }}</span></strong>
            <p v-if="line.note" data-testid="receipt-note">{{ line.note }}</p>
          </div>
          <details class="task-detail">
            <summary>查看任务 {{ store.id }} {{ store.complete ? '回执明细' : '明细' }}</summary>
            <p v-if="store.complete" class="submitted">回执人 {{ store.completedBy }}　{{ store.completedAt?.replace('T', ' ') }}</p>
            <div class="receipt-scroll" tabindex="0" role="region" :aria-label="store.storeName + '逐批核查明细'">
              <table class="receipt-table">
                <thead><tr><th scope="col">批次</th><th scope="col">应核查</th>
                  <template v-if="store.complete"><th scope="col">实收</th><th scope="col">尚存</th><th scope="col">已售</th></template>
                </tr></thead>
                <tbody><template v-for="line in store.lines" :key="line.lotId">
                  <tr><th scope="row">{{ line.lotNo }}</th><td>{{ quantity(line.expected) }}</td>
                    <template v-if="store.complete"><td>{{ quantity(line.received) }}</td><td>{{ quantity(line.remaining) }}</td><td>{{ quantity(line.sold) }}</td></template>
                  </tr>
                  <tr v-if="line.note && !store.differences.includes(line)" class="line-note"><td :colspan="store.complete ? 5 : 2">{{ line.note }}</td></tr>
                </template></tbody>
              </table>
            </div>
          </details>
        </div>
      </section>
    </div>
  </article>
</template>

<style scoped>
.recall-record {
  min-width: 0;
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 7px;
  overflow-wrap: anywhere;
}
.record-head { display: flex; align-items: center; flex-wrap: wrap; gap: 9px 24px; padding: 18px 24px; border-bottom: 1px solid var(--line); }
.record-identifiers, .record-roots, .record-meta, .receipt-counts, .shop-head, .area-title { display: flex; align-items: baseline; flex-wrap: wrap; }
.record-identifiers { gap: 9px 22px; }
.record-identifiers h2 { font-size: 27px; line-height: 1.1; font-variant-numeric: tabular-nums; }
.record-roots { gap: 4px 9px; }
.record-roots .quiet, .record-meta, .reason span, .area-title > span, .product-name, .receipt-counts, .submitted { color: var(--muted); }
.record-roots .quiet, .record-meta, .reason span { font-size: 14px; }
.source-lot { font-weight: 550; }
.source-lot b { color: var(--blue-dark); }
.record-meta { margin-left: auto; gap: 3px 15px; }
.reason { flex: 1 0 100%; font-size: 15px; line-height: 1.55; }
.reason span { margin-right: 8px; }
.record-body { display: grid; grid-template-columns: minmax(0, 1.8fr) minmax(300px, 1fr); }
.ledger-area, .receipt-area { min-width: 0; padding: 21px 24px 18px; }
.receipt-area { border-left: 1px solid var(--line); }
.area-title { justify-content: space-between; gap: 6px; margin-bottom: 14px; }
.area-title h3 { font-size: 22px; font-weight: 670; line-height: 1.35; }
.area-title > span { font-size: 14px; }
.ledger-scroll, .receipt-scroll { overflow-x: auto; max-width: 100%; overscroll-behavior-x: contain; }
.ledger-scroll:focus-visible, .receipt-scroll:focus-visible { outline: 2px solid var(--blue); outline-offset: 2px; }
.ledger, .receipt-table { width: 100%; border-collapse: separate; border-spacing: 0; table-layout: fixed; font-variant-numeric: tabular-nums; }
.ledger th, .ledger td { padding: 10px 14px; text-align: left; vertical-align: middle; border-bottom: 1px solid var(--line); }
.ledger thead th { background: #f1f4f8; color: #435169; font-size: 14px; font-weight: 600; }
.ledger thead small { display: block; font-size: 12px; font-weight: 500; }
.ledger th:first-child { width: clamp(105px, 17vw, 205px); position: sticky; z-index: 1; left: 0; }
.ledger tbody th { background: #fff; }
.ledger .amount { text-align: right; }
.ledger tbody td { font-size: 18px; }
.batch { font-size: 16px; font-weight: 680; }
.product-name { display: block; font-size: 13px; font-weight: 500; }
.ledger tfoot th, .ledger tfoot td { background: #edf2fb; color: var(--ink); border-bottom: 0; padding-block: 9px; font-weight: 700; }
.ledger tfoot td { font-size: 21px; }
.ledger .frozen, .ledger tfoot .total-frozen, .differs, .receipt-counts .differs b { color: var(--red); }
.material-area { margin-top: 20px; }
.material-area h3 { font-size: 16px; margin-bottom: 8px; }
.material-list { display: flex; gap: 9px 25px; flex-wrap: wrap; }
.material-list > div, .material-list dt, .material-list dt > span { display: flex; align-items: baseline; gap: 6px; flex-wrap: wrap; }
.material-list dd { color: var(--red); font-size: 15px; font-weight: 650; font-variant-numeric: tabular-nums; }
.material-list dt > span { font-size: 14px; color: var(--muted); }
.material-list dd > span { font-size: 14px; }
.material-list dt small { font-size: 12px; }
.shop { padding-block: 13px; border-top: 1px solid var(--line); }
.shop:last-child { padding-bottom: 0; }
.shop-head { gap: 8px; }
.shop h4 { font-size: 17px; margin: 0; }
.status { color: #4f5c70; font-size: 13px; font-weight: 600; }
.status.complete { color: var(--blue-dark); }
.receipt-counts { gap: 5px 22px; margin-block: 6px 8px; font-size: 14px; }
.receipt-counts b { font-size: 23px; color: var(--ink); font-variant-numeric: tabular-nums; }
.difference { margin-block: 9px; border-left: 3px solid #b4555b; background: #fbf1f2; padding: 9px 11px; }
.difference strong { font-size: 14px; color: var(--red); }
.difference strong span { margin-left: 4px; }
.difference p { margin-top: 4px; font-size: 14px; line-height: 1.55; color: #4a3038; }
.task-detail summary { min-height: 28px; line-height: 28px; width: fit-content; }
.submitted { margin: 5px 0; font-size: 12px; }
.receipt-table { margin-top: 5px; }
.receipt-table th, .receipt-table td { padding: 5px 3px; font-size: 13px; text-align: right; border-bottom: 1px solid var(--line); }
.receipt-table th:first-child, .receipt-table .line-note td { text-align: left; width: 28%; }
.receipt-table thead th { font-size: 12px; color: var(--muted); }
.wrap { overflow-wrap: anywhere; }
@media (max-width: 900px) {
  .record-body { grid-template-columns: 1fr; }
  .receipt-area { border-left: 0; border-top: 1px solid var(--line); }
}
@media (max-width: 600px) {
  .record-head, .ledger-area, .receipt-area { padding: 14px; }
  .record-head { gap: 8px; }
  .record-meta { margin-left: 0; gap: 4px 12px; }
  .area-title { margin-bottom: 10px; }
  .area-title h3 { font-size: 19px; }
  .ledger th, .ledger td { padding: 8px; }
  .ledger th:first-child { width: 105px; }
  .ledger tbody td { font-size: 16px; }
  .material-list { flex-direction: column; }
  .material-list > div { justify-content: space-between; }
  .material-area { margin-top: 15px; }
}
</style>
