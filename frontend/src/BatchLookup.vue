<script setup>
import { ref } from 'vue'
import { requestJson } from './api.js'
import { categoryLabels, documentHref } from './navigation.js'

const query = ref('')
const busy = ref(false)
const error = ref('')
const result = ref(null)
let latestRequest = 0
let lastKeyword = ''

async function lookup(lotNo = query.value) {
  const keyword = lotNo.trim()
  const attempt = ++latestRequest
  lastKeyword = keyword
  query.value = keyword
  error.value = ''
  result.value = null
  if (!keyword) {
    busy.value = false
    error.value = '请先输入要查询的批号。'
    return
  }
  busy.value = true
  try {
    const rows = await requestJson('/api/lots?lotNo=' + encodeURIComponent(keyword))
    if (attempt === latestRequest) result.value = { keyword, rows }
  } catch (e) {
    if (attempt === latestRequest) error.value = e.message
  } finally {
    if (attempt === latestRequest) busy.value = false
  }
}
function refresh() {
  if (lastKeyword && query.value.trim() === lastKeyword) lookup(lastKeyword)
}
defineExpose({ lookup, refresh })
</script>

<template>
  <aside class="panel lookup" aria-labelledby="lookup-title">
    <div class="panel-heading"><h2 id="lookup-title">批次查询</h2></div>
    <form novalidate @submit.prevent="lookup()">
      <label for="query">批号</label>
      <div class="search-bar">
        <input id="query" v-model="query" :disabled="busy" placeholder="输入完整批号" autocomplete="off" spellcheck="false" />
        <button class="secondary" type="submit" :disabled="busy">{{ busy ? '查询中…' : '查询' }}</button>
      </div>
    </form>
    <div class="lookup-response" aria-live="polite" :aria-busy="busy">
      <p v-if="error" class="error notice" role="alert">{{ error }}</p>
      <div v-else-if="result?.rows.length" class="result-list">
        <article v-for="row in result.rows" :key="row.lotNo" class="record">
          <div class="record-head"><strong>{{ row.lotNo }}</strong><span v-if="row.category">{{ categoryLabels[row.category] }}</span></div>
          <dl>
            <div><dt>品种</dt><dd>{{ row.itemName }}</dd></div>
            <div><dt>在仓数量</dt><dd class="record-qty">{{ row.onHand }} <small>{{ row.unit }}</small></dd></div>
            <div v-if="row.status"><dt>批次状态</dt><dd :class="{ 'freeze-tag': row.status === 'HELD' }">{{ { OPEN: '正常', HELD: '已冻结' }[row.status] || row.status }}</dd></div>
            <div v-if="row.sourceNo || row.receiptNo"><dt>来源单据</dt><dd>
              <a :href="documentHref(row.sourceType === 'PRODUCTION' ? 'production' : 'receipt', row.sourceNo || row.receiptNo)">{{ row.sourceNo || row.receiptNo }}</a>
            </dd></div>
          </dl>
        </article>
      </div>
      <div v-else class="blank-result">
        <span class="search-icon" aria-hidden="true"></span>
        <strong>{{ busy ? '正在查找批次…' : result ? '未找到该批次' : '等待查询' }}</strong>
        <p>{{ result ? '请核对批号「' + result.keyword + '」。' : '可查询原料、半成品及成品的在仓数量和来源单据。' }}</p>
      </div>
    </div>
  </aside>
</template>
