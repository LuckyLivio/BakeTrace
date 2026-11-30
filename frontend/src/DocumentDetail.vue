<script setup>
import { ref, watch } from 'vue'
import { requestJson } from './api.js'
import { operations } from './navigation.js'

const props = defineProps({ type: { type: String, required: true }, number: { type: String, required: true }, line: Number })
const document = ref(null)
const detailPanel = ref(null)
const error = ref('')
const copying = ref('')
let latestRequest = 0
async function load() {
  const attempt = ++latestRequest
  error.value = ''
  copying.value = ''
  document.value = null
  try {
    const result = await requestJson('/api/documents/' + props.type + '/' + encodeURIComponent(props.number))
    if (attempt === latestRequest) document.value = result
  } catch (e) {
    if (attempt === latestRequest) error.value = e.message
  }
}
watch(() => [props.type, props.number], load, { immediate: true })
watch([document, () => props.line], () => {
  const row = detailPanel.value?.querySelector('tr.highlighted')
  if (!row?.isConnected) return
  const box = row.getBoundingClientRect()
  if (box.top < 0 || box.bottom > window.innerHeight) row.scrollIntoView({block:'center'})
}, {flush:'post'})

async function copyLink() {
  try {
    await navigator.clipboard.writeText(location.href)
    copying.value = '链接已复制'
  } catch {
    copying.value = '请复制浏览器地址栏中的链接。'
  }
}
</script>

<template>
  <section ref="detailPanel" class="panel detail-panel" aria-labelledby="detail-title">
    <div class="panel-heading">
      <h2 id="detail-title">{{ operations[type].name }}原始记录</h2>
      <button type="button" class="secondary compact" @click="copyLink">复制单据链接</button>
    </div>
    <p v-if="copying" class="copy-status" role="status">{{ copying }}</p>
    <div v-if="error" class="notice error" role="alert">{{ error }} <button type="button" class="text-button" @click="load">重新加载</button></div>
    <p v-else-if="!document" class="loading" role="status">正在读取原始单据…</p>
    <template v-else>
      <dl class="document-meta">
        <div><dt>单据编号</dt><dd data-testid="document-no">{{ document.documentNo }}</dd></div>
        <div v-if="type === 'receipt'"><dt>进货凭证号</dt><dd>{{ document.sourceRef }}</dd></div>
        <div v-if="type === 'shipment'"><dt>收货门店</dt><dd>{{ document.storeName }}</dd></div>
        <template v-if="type === 'production'">
          <div><dt>产出批号</dt><dd>{{ document.outputLotNo }}</dd></div>
          <div><dt>产出品种</dt><dd>{{ document.outputItemName }}</dd></div>
          <div><dt>产出数量</dt><dd>{{ document.outputQuantity }} {{ document.outputUnit }}</dd></div>
        </template>
      </dl>
      <h3 class="detail-subhead">{{ type === 'production' ? '实际投料明细' : type === 'receipt' ? '入库明细' : '出库明细' }}</h3>
      <div class="table-viewport">
        <table class="line-table detail-table">
          <thead><tr><th scope="col">行号</th><th scope="col">批号</th><th scope="col">品种</th><th scope="col">数量</th></tr></thead>
          <tbody><tr v-for="row in document.lines" :key="row.lineNo" :class="{ highlighted: row.lineNo === line }"><td>{{ row.lineNo }}</td><td>{{ row.lotNo }}</td><td>{{ row.itemName }}</td><td>{{ row.quantity }} {{ row.unit }}</td></tr></tbody>
        </table>
      </div>
    </template>
  </section>
</template>
