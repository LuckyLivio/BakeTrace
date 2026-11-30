<script setup>
import { computed, onActivated, onMounted, reactive, ref, watch } from 'vue'
import { requestJson } from './api.js'
import BatchLookup from './BatchLookup.vue'
import LineItem from './LineItem.vue'
import { categoryLabels, documentHref, operations, recallHref } from './navigation.js'

const props = defineProps({ type: { type: String, required: true } })
const isReceipt = props.type === 'receipt'
const isProduction = props.type === 'production'
const documentName = operations[props.type].name
const endpoints = {
  receipt: ['/api/items', '/api/receipts'],
  production: ['/api/output-items', '/api/productions'],
  shipment: ['/api/stores', '/api/shipments']
}
const [catalogUrl, postUrl] = endpoints[props.type]
let nextLine = 1
const newLine = () => ({ key: nextLine++, lotNo: '', quantity: '' })
const form = reactive({ choice: '', lotNo: '', quantity: '', sourceRef: '', lines: isReceipt ? [] : [newLine()] })
const catalog = ref([])
const selected = computed(() => catalog.value.find(item => item.id === form.choice))
const catalogBusy = ref(false)
const catalogError = ref('')
const posting = ref(false)
const error = ref('')
const frozen = ref(null)
const confirmed = ref(null)
const revision = ref(0)
const lookupPanel = ref(null)
let requestId = ''

watch(form, () => {
  requestId = ''
  error.value = ''
  frozen.value = null
  confirmed.value = null
}, { flush: 'sync' })

async function loadCatalog() {
  catalogBusy.value = true
  catalogError.value = ''
  try {
    catalog.value = await requestJson(catalogUrl)
    if (catalog.value.length === 1) form.choice = catalog.value[0].id
  } catch (e) {
    catalogError.value = e.message
  } finally {
    catalogBusy.value = false
  }
}
onMounted(loadCatalog)
onActivated(() => {
  revision.value++
  lookupPanel.value?.refresh()
})

const isPositive = value => /^\d+(?:\.\d+)?$/.test(value.trim()) && /[1-9]/.test(value)

function validate() {
  if (!selected.value) return isReceipt ? '请选择原料品种。' : isProduction ? '请选择产出品种。' : '请选择收货门店。'
  if (isReceipt || isProduction) {
    if (!form.lotNo.trim()) return isReceipt ? '请填写原料批号。' : '请填写产出批号。'
    if (!isPositive(form.quantity)) return isReceipt ? '入库数量必须为大于零的数字。' : '产出数量必须为大于零的数字。'
  }
  if (isReceipt) return form.sourceRef.trim() ? '' : '请填写进货凭证号。'
  if (!form.lines.length) return isProduction ? '请添加至少一行投料明细。' : '请添加至少一行出库明细。'
  for (const [index, line] of form.lines.entries()) {
    if (!line.lotNo.trim()) return '第 ' + (index + 1) + ' 行缺少批号。'
    if (!isPositive(line.quantity)) return '第 ' + (index + 1) + ' 行数量必须为大于零的数字。'
  }
  return ''
}

function payload() {
  if (isReceipt) {
    return { itemId: form.choice, lotNo: form.lotNo.trim(), quantity: form.quantity.trim(), sourceRef: form.sourceRef.trim() }
  }
  const lines = form.lines.map(line => ({ lotNo: line.lotNo.trim(), quantity: line.quantity.trim() }))
  if (isProduction) {
    return { outputItemId: form.choice, outputLotNo: form.lotNo.trim(), outputQuantity: form.quantity.trim(), lines }
  }
  return { storeId: form.choice, lines }
}

async function post() {
  if (posting.value || confirmed.value) return
  frozen.value = null
  error.value = validate()
  if (error.value) return
  posting.value = true
  try {
    // Keep the key across failed attempts, including a response lost after the server committed.
    requestId ||= crypto.randomUUID()
    const posted = await requestJson(postUrl, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ ...payload(), requestId })
    })
    confirmed.value = { number: isReceipt ? posted.receiptNo : posted.documentNo, lotNo: form.lotNo.trim() }
    revision.value++
    lookupPanel.value?.refresh()
  } catch (e) {
    error.value = e.message
    if (e.status === 409 && e.data?.code === 'LOT_FROZEN') {
      frozen.value = e.data
      revision.value++
      lookupPanel.value?.refresh()
    }
  } finally {
    posting.value = false
  }
}
</script>

<template>
  <div class="workspace">
    <section class="panel editor" aria-labelledby="entry-title">
      <div class="panel-heading">
        <h2 id="entry-title">新建{{ documentName }}</h2>
        <span class="required-note">全部必填</span>
      </div>
      <form novalidate @submit.prevent="post">
        <fieldset :disabled="posting">
          <div class="fields" :class="{ 'output-fields': isProduction }">
            <div class="field">
              <label :for="isReceipt ? 'item' : isProduction ? 'output-item' : 'store'">
                {{ isReceipt ? '原料品种' : isProduction ? '产出品种' : '收货门店' }}
              </label>
              <select :id="isReceipt ? 'item' : isProduction ? 'output-item' : 'store'" v-model="form.choice" required
                      :disabled="catalogBusy || !catalog.length">
                <option disabled value="">{{ catalogBusy ? '正在读取…' : isReceipt ? '选择原料品种' : isProduction ? '选择产出品种' : '选择收货门店' }}</option>
                <option v-for="item in catalog" :key="item.id" :value="item.id">{{ item.name }}{{ isProduction && item.category ? ' · ' + categoryLabels[item.category] : '' }}</option>
              </select>
              <div v-if="catalogError" class="inline-error" role="alert">{{ catalogError }} <button class="text-button" type="button" @click="loadCatalog">重新加载</button></div>
              <p v-else-if="!catalogBusy && !catalog.length" class="inline-error">{{ !isReceipt && !isProduction ? '尚无可选门店。' : '尚无可选品种。' }}</p>
            </div>
            <template v-if="isReceipt || isProduction">
              <div class="field">
                <label :for="isReceipt ? 'lot' : 'output-lot'">{{ isReceipt ? '原料批号' : '产出批号' }}</label>
                <input :id="isReceipt ? 'lot' : 'output-lot'" v-model="form.lotNo" required :placeholder="isReceipt ? '输入原料包装上的批号' : '输入新产出批号'" autocomplete="off" spellcheck="false" />
              </div>
              <div class="field">
                <label :for="isReceipt ? 'quantity' : 'output-qty'">{{ isReceipt ? '入库数量' : '产出数量' }}</label>
                <div class="quantity-field">
                  <input :id="isReceipt ? 'quantity' : 'output-qty'" v-model="form.quantity" required inputmode="decimal" placeholder="填写实际数量" aria-describedby="quantity-unit" />
                  <span id="quantity-unit">{{ selected?.unit }}</span>
                </div>
              </div>
            </template>
            <div v-if="isReceipt" class="field">
              <label for="source">进货凭证号</label>
              <input id="source" v-model="form.sourceRef" required placeholder="输入送货单或进货单号" autocomplete="off" spellcheck="false" />
            </div>
          </div>

          <div v-if="!isReceipt" class="line-section">
            <div class="subheading">
              <h3>{{ isProduction ? '实际投料明细' : '出库明细' }}</h3>
              <button type="button" class="add" data-testid="add-line" @click="form.lines.push(newLine())"><span aria-hidden="true">＋</span> 添加明细行</button>
            </div>
            <table class="line-table editor-table">
              <thead><tr><th scope="col">行</th><th scope="col">{{ isProduction ? '投入批号' : '成品批号' }}</th><th scope="col">{{ isProduction ? '实际耗用量' : '实发数量' }}</th><th scope="col">操作</th></tr></thead>
              <tbody>
                <LineItem v-for="(row, i) in form.lines" :key="row.key" :row="row" :index="i + 1" :type="type" :revision="revision"
                          @update-lot="row.lotNo = $event" @update-quantity="row.quantity = $event" @remove="form.lines.splice(i, 1)" />
                <tr v-if="!form.lines.length"><td colspan="4" class="empty-line">点击「添加明细行」录入批号和数量。</td></tr>
              </tbody>
            </table>
          </div>
        </fieldset>
        <div v-if="error" class="notice error" role="alert">
          <template v-if="frozen">
            <strong class="freeze-tag">{{ isProduction ? '投料被拦截' : '出库被拦截' }}</strong>
            批号 {{ frozen.lotNo }} 已冻结，本单未扣库存。
            <a v-if="frozen.recallNo" :href="recallHref(frozen.recallNo)" data-testid="frozen-recall">召回单 {{ frozen.recallNo }}</a>
          </template>
          <template v-else>{{ error }}</template>
        </div>
        <div v-if="confirmed" class="notice success" role="status">
          <span class="check" aria-hidden="true">✓</span>
          <div><strong>{{ documentName }}已过账</strong>
            <a :href="documentHref(type, confirmed.number)" data-testid="open-document">{{ confirmed.number }} <span aria-hidden="true">↗</span></a>
          </div>
          <button v-if="isReceipt || isProduction" type="button" class="text-button" @click="lookupPanel.lookup(confirmed.lotNo)">查回此批次</button>
        </div>
        <div class="form-actions">
          <button type="submit" class="primary" data-testid="post-document" :disabled="posting || !catalog.length || !!confirmed">
            {{ posting ? '正在过账…' : confirmed ? '已过账' : isReceipt ? '确认入库' : isProduction ? '确认生产投料' : '确认出库' }}
          </button>
        </div>
      </form>
    </section>
    <BatchLookup ref="lookupPanel" />
  </div>
</template>
