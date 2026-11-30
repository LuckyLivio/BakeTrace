<script setup>
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { requestJson } from './api.js'

const items = ref([])
const loadingItems = ref(false)
const itemsError = ref('')
const form = reactive({ itemId: '', lotNo: '', quantity: '', sourceRef: '' })
const selectedItem = computed(() => items.value.find(item => item.id === form.itemId))
const submitting = ref(false)
const formError = ref('')
const receipt = ref(null)
let requestId = ''

const query = ref('')
const searching = ref(false)
const searchError = ref('')
const searchResult = ref(null)

watch(form, () => {
  requestId = ''
  receipt.value = null
  formError.value = ''
}, { flush: 'sync' })

async function loadItems() {
  if (loadingItems.value) return
  loadingItems.value = true
  itemsError.value = ''
  try {
    items.value = await requestJson('/api/items')
    if (items.value.length === 1) form.itemId = items.value[0].id
  } catch (error) {
    itemsError.value = error.message
  } finally {
    loadingItems.value = false
  }
}

function validateForm() {
  if (!selectedItem.value) return '请选择原料品种。'
  if (!form.lotNo.trim()) return '请填写本次收到的原料批号。'
  const amount = form.quantity.trim()
  if (!/^\d+(?:\.\d+)?$/.test(amount) || !/[1-9]/.test(amount)) {
    return '入库数量必须为大于零的数字。'
  }
  if (!form.sourceRef.trim()) return '请填写进货凭证号。'
  return ''
}

async function saveReceipt() {
  if (submitting.value || loadingItems.value) return
  formError.value = validateForm()
  if (formError.value) return
  submitting.value = true
  try {
    // A lost response can be retried with the same key until a field changes.
    requestId ||= crypto.randomUUID()
    receipt.value = await requestJson('/api/receipts', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({
        requestId,
        itemId: form.itemId,
        lotNo: form.lotNo.trim(),
        quantity: form.quantity.trim(),
        sourceRef: form.sourceRef.trim()
      })
    })
  } catch (error) {
    formError.value = error.message
  } finally {
    submitting.value = false
  }
}

async function lookup(lotNo = query.value) {
  if (searching.value) return
  const keyword = lotNo.trim()
  searchError.value = ''
  searchResult.value = null
  if (!keyword) {
    searchError.value = '请先输入要查询的批号。'
    return
  }
  query.value = keyword
  searching.value = true
  try {
    const rows = await requestJson('/api/lots?lotNo=' + encodeURIComponent(keyword))
    searchResult.value = { keyword, rows }
  } catch (error) {
    searchError.value = error.message
  } finally {
    searching.value = false
  }
}

onMounted(loadItems)
</script>

<template>
  <header class="masthead">
    <div class="masthead-inner">
      <div class="brand">
        <span class="brand-mark" aria-hidden="true"><i></i><i></i><i></i></span>
        <span lang="en">BakeTrace</span>
      </div>
      <span class="system-name">食品批次追溯系统</span>
    </div>
  </header>

  <main>
    <div class="page-heading">
      <p class="section-name">仓库工作台</p>
      <h1>原料入库</h1>
      <p class="intro">按进货凭证登记原料，凭批号核对入库后的在仓数量。</p>
    </div>

    <div class="workspace">
      <section class="panel entry-panel" aria-labelledby="entry-title">
        <div class="panel-heading">
          <h2 id="entry-title">新建入库单</h2>
          <span class="heading-note">全部必填</span>
        </div>

        <form novalidate @submit.prevent="saveReceipt">
          <fieldset class="fields" :disabled="submitting">
            <div class="field">
              <label for="item">原料品种</label>
              <select id="item" v-model="form.itemId" required :disabled="loadingItems || !items.length">
                <option value="" disabled>{{ loadingItems ? '正在读取品种…' : '请选择原料品种' }}</option>
                <option v-for="item in items" :key="item.id" :value="item.id">{{ item.name }}</option>
              </select>
              <div v-if="itemsError" class="inline-error" role="alert">
                {{ itemsError }} <button type="button" class="text-button" @click="loadItems">重新加载</button>
              </div>
              <p v-else-if="!loadingItems && !items.length" class="inline-error">尚无可选原料品种。</p>
            </div>
            <div class="field">
              <label for="lot">原料批号</label>
              <input id="lot" v-model="form.lotNo" required placeholder="输入原料包装上的批号" autocomplete="off" spellcheck="false" />
            </div>
            <div class="field">
              <label for="quantity">入库数量</label>
              <div class="unit-input">
                <input id="quantity" v-model="form.quantity" required inputmode="decimal" placeholder="填写实际收货数量" aria-describedby="unit" />
                <span id="unit" class="unit">{{ selectedItem?.unit }}</span>
              </div>
            </div>
            <div class="field">
              <label for="source">进货凭证号</label>
              <input id="source" v-model="form.sourceRef" required placeholder="输入送货单或进货单号" autocomplete="off" spellcheck="false" />
            </div>
          </fieldset>

          <p v-if="formError" class="notice error" role="alert">{{ formError }}</p>
          <div v-if="receipt" class="notice success" role="status">
            <strong>入库已确认</strong>
            <span>批号 {{ receipt.lotNo }} · 入库单号 {{ receipt.receiptNo }}</span>
            <button type="button" class="text-button" :disabled="searching" @click="lookup(receipt.lotNo)">查回此批次 →</button>
          </div>
          <div class="form-actions">
            <button class="primary-button" type="submit" :disabled="submitting || !items.length || !!receipt">
              {{ submitting ? '正在登记…' : receipt ? '已登记' : '确认入库' }}
            </button>
          </div>
        </form>
      </section>

      <section class="panel query-panel" aria-labelledby="query-title">
        <div class="panel-heading"><h2 id="query-title">批次查询</h2></div>
        <form novalidate @submit.prevent="lookup()">
          <label for="query">原料批号</label>
          <div class="search-bar">
            <input id="query" v-model="query" required :disabled="searching" placeholder="输入完整批号" autocomplete="off" spellcheck="false" />
            <button class="secondary-button" type="submit" :disabled="searching">{{ searching ? '查询中…' : '查询' }}</button>
          </div>
        </form>
        <div class="result-region" aria-live="polite" :aria-busy="searching">
          <p v-if="searchError" class="notice error" role="alert">{{ searchError }}</p>
          <div v-else-if="searchResult?.rows.length" class="result-list">
            <article v-for="row in searchResult.rows" :key="row.lotNo" class="record">
              <div class="record-header"><span>批次记录</span><strong>{{ row.lotNo }}</strong></div>
              <dl>
                <div><dt>原料品种</dt><dd>{{ row.itemName }}</dd></div>
                <div><dt>在仓数量</dt><dd class="balance">{{ row.onHand }} <small>{{ row.unit }}</small></dd></div>
                <div><dt>入库单号</dt><dd>{{ row.receiptNo }}</dd></div>
              </dl>
            </article>
          </div>
          <div v-else class="empty-state">
            <span class="document-icon" aria-hidden="true"><i></i><i></i></span>
            <strong>{{ searching ? '正在查找批次…' : searchResult ? '未找到该批次' : '等待查询' }}</strong>
            <p v-if="searchResult">没有找到批号「{{ searchResult.keyword }}」的入库记录。</p>
            <p v-else-if="!searching">查询后可查看原料、在仓数量和入库单号。</p>
          </div>
        </div>
      </section>
    </div>
  </main>
</template>
