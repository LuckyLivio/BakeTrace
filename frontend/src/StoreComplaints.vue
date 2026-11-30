<script setup>
import { onActivated, ref, watch } from 'vue'
import { postJson, requestJson } from './api.js'
const entries = ref([]), lotNo = ref(''), description = ref(''), choice = ref('')
const matches = ref([]), matched = ref(''), saved = ref(null)
const finding = ref(false), posting = ref(false), error = ref(''), listError = ref('')
let matchVersion = 0
async function loadList() {
  listError.value = ''
  try { entries.value = await requestJson('/api/complaints') }
  catch (e) { listError.value = e.message }
}
onActivated(loadList)
watch(lotNo, () => { ++matchVersion; finding.value = false; matches.value = []; matched.value = ''; choice.value = ''; error.value = ''; saved.value = null })
watch([description,choice], () => { saved.value = null; error.value = '' })
async function findShipments() {
  const lot = lotNo.value.trim()
  const version = ++matchVersion
  error.value = ''; saved.value = null; choice.value = ''; matches.value = []; matched.value = ''
  if (!lot) { error.value = '请先输入收到的成品批号。'; return }
  finding.value = true
  try {
    const data = await requestJson('/api/complaints/matches?lotNo=' + encodeURIComponent(lot))
    if (version !== matchVersion) return
    matched.value = lot; matches.value = data
    if (data.length === 1) choice.value = data[0].shipLineId
    if (!data.length) error.value = '本店没有该成品批号的发货明细。'
  } catch (e) { if (version === matchVersion) error.value = e.message }
  finally { if (version === matchVersion) finding.value = false }
}
async function submit() {
  if (posting.value || saved.value) return
  error.value = ''
  if (!matches.value.length || matched.value !== lotNo.value.trim()) { error.value = '请先查找本店的发货明细。'; return }
  if (!description.value.trim()) { error.value = '请填写投诉情况。'; return }
  posting.value = true
  try {
    saved.value = await postJson('/api/complaints', {lotNo:matched.value,shipLineId:choice.value || null,description:description.value.trim()})
    await loadList()
  } catch (e) { error.value = e.message }
  finally { posting.value = false }
}
</script>
<template>
  <div class="store-columns">
    <section class="panel">
      <div class="panel-heading"><h2>登记投诉</h2></div>
      <form novalidate @submit.prevent="submit">
        <fieldset class="stack-fields" :disabled="posting">
          <div><label for="complaint-lot">成品批号</label><div class="search-bar"><input id="complaint-lot" v-model="lotNo" placeholder="输入本店收到的成品批号" autocomplete="off" /><button type="button" class="secondary" data-testid="match-shipments" :disabled="finding" @click="findShipments">{{ finding ? '查找中…' : '查找本店发货' }}</button></div></div>
          <div><label for="shipment-line">本店出库明细</label><select id="shipment-line" v-model="choice" :disabled="!matches.length">
            <option value="">{{ matches.length > 1 ? '按批号关联本店全部匹配（' + matches.length + ' 条）' : '请先查找批号' }}</option>
            <option v-for="m in matches" :key="m.shipLineId" :value="m.shipLineId">{{ m.documentNo }} / 第{{ m.lineNo }}行 · {{ m.itemName }} · {{ m.quantity }} {{ m.unit }}</option>
          </select></div>
          <div><label for="complaint-text">投诉情况</label><textarea id="complaint-text" v-model="description" rows="3" maxlength="512" placeholder="记录顾客反映的问题及核实情况"></textarea></div>
        </fieldset>
        <p v-if="error" class="notice error" role="alert">{{ error }}</p>
        <p v-if="saved" class="notice success" role="status">✓ 投诉已登记 · {{ saved.complaintNo || saved.id }}</p>
        <div class="form-actions"><button class="primary" type="submit" data-testid="submit-complaint" :disabled="posting || !!saved">{{ posting ? '正在登记…' : '登记投诉' }}</button></div>
      </form>
    </section>
    <section class="panel"><div class="panel-heading"><h2>本店投诉记录</h2><button class="secondary compact" @click="loadList">刷新</button></div>
      <p v-if="listError" class="notice error" role="alert">{{ listError }}</p>
      <p v-else-if="!entries.length" class="empty-note">本店暂无投诉。</p>
      <article v-for="c in entries" :key="c.id" class="history-entry"><h3>{{ c.complaintNo || c.id }} · {{ c.lotNo }}</h3><p>{{ c.itemName }} · {{ c.description }}</p>
        <p v-for="m in c.matches" :key="m.shipLineId" class="muted">{{ m.documentNo }} / 第{{ m.lineNo }}行 · {{ m.quantity }} {{ m.unit }}</p>
      </article>
    </section>
  </div>
</template>
